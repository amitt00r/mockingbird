package com.mockinterviewer.speech;

/**
 * The speaker model's input ({@link SpeakerMatcher}): 80 log mel filterbank energies for every 10 ms of 16 kHz audio,
 * computed the way Kaldi does (25 ms Hamming windows, pre-emphasis, no dither), since the model was trained on those.
 * Pure.
 */
public final class MelFilterbank
{

    public static final int BINS = 80;
    public static final int FRAME_SAMPLES = 400;
    public static final int SHIFT_SAMPLES = 160;
    public static final int FFT_SIZE = 512;
    public static final double PRE_EMPHASIS = 0.97;
    public static final double LOW_HZ = 20;
    /** Kaldi reads samples as 16-bit integers. */
    public static final double SAMPLE_SCALE = 32768;
    public static final double MIN_ENERGY = 1.1920928955078125e-7;

    private static final double[] WINDOW = window();
    private static final double[][] FILTERS = filters();

    private MelFilterbank()
    {
    }

    /** @return [frame][bin], each bin's mean over the audio removed; no frames when it is shorter than one window */
    public static float[][] features(float[] samples)
    {
        int frames = samples.length < FRAME_SAMPLES ? 0 : 1 + (samples.length - FRAME_SAMPLES) / SHIFT_SAMPLES;
        float[][] features = new float[frames][BINS];
        double[] mean = new double[BINS];
        for (int f = 0; f < frames; f++)
        {
            double[] power = power(samples, f * SHIFT_SAMPLES);
            for (int b = 0; b < BINS; b++)
            {
                double energy = 0;
                for (int k = 0; k < power.length; k++)
                {
                    energy += FILTERS[b][k] * power[k];
                }
                features[f][b] = (float) Math.log(Math.max(energy, MIN_ENERGY));
                mean[b] += features[f][b] / frames;
            }
        }
        for (float[] frame : features)
        {
            for (int b = 0; b < BINS; b++)
            {
                frame[b] -= (float) mean[b];
            }
        }
        return features;
    }

    private static double[] power(float[] samples, int from)
    {
        double[] re = new double[FFT_SIZE];
        double[] im = new double[FFT_SIZE];
        double mean = 0;
        for (int i = 0; i < FRAME_SAMPLES; i++)
        {
            re[i] = samples[from + i] * SAMPLE_SCALE;
            mean += re[i] / FRAME_SAMPLES;
        }
        for (int i = FRAME_SAMPLES - 1; i >= 0; i--)
        {
            double previous = re[Math.max(0, i - 1)] - mean;
            re[i] = (re[i] - mean - PRE_EMPHASIS * previous) * WINDOW[i];
        }
        fft(re, im);
        double[] power = new double[FFT_SIZE / 2];
        for (int k = 0; k < power.length; k++)
        {
            power[k] = re[k] * re[k] + im[k] * im[k];
        }
        return power;
    }

    /** In-place radix-2 FFT. */
    private static void fft(double[] re, double[] im)
    {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++)
        {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1)
            {
                j ^= bit;
            }
            j ^= bit;
            if (i < j)
            {
                double swap = re[i];
                re[i] = re[j];
                re[j] = swap;
            }
        }
        for (int size = 2; size <= n; size <<= 1)
        {
            for (int k = 0; k < size / 2; k++)
            {
                double angle = -2 * Math.PI * k / size;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                for (int a = k; a < n; a += size)
                {
                    int b = a + size / 2;
                    double r = re[b] * cos - im[b] * sin;
                    double i = re[b] * sin + im[b] * cos;
                    re[b] = re[a] - r;
                    im[b] = im[a] - i;
                    re[a] += r;
                    im[a] += i;
                }
            }
        }
    }

    private static double[] window()
    {
        double[] window = new double[FRAME_SAMPLES];
        for (int i = 0; i < FRAME_SAMPLES; i++)
        {
            window[i] = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (FRAME_SAMPLES - 1));
        }
        return window;
    }

    private static double[][] filters()
    {
        double low = mel(LOW_HZ);
        double step = (mel(SpeechToText.SAMPLE_RATE / 2.0) - low) / (BINS + 1);
        double[][] filters = new double[BINS][FFT_SIZE / 2];
        for (int b = 0; b < BINS; b++)
        {
            double left = low + b * step;
            for (int k = 0; k < FFT_SIZE / 2; k++)
            {
                double mel = mel((double) k * SpeechToText.SAMPLE_RATE / FFT_SIZE);
                filters[b][k] = Math.max(0, Math.min((mel - left) / step, (left + 2 * step - mel) / step));
            }
        }
        return filters;
    }

    private static double mel(double hz)
    {
        return 1127 * Math.log(1 + hz / 700);
    }
}
