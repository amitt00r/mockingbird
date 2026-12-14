package com.mockinterviewer.speech;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * Splits streamed microphone audio into phrases for Whisper, which transcribes whole recordings rather than a stream:
 * a phrase starts when the sound rises above the background and ends at a pause. Pure, and not thread-safe.
 *
 * <p>It learns from the voice detector: when that finds no speech in a phrase (music, a TV in another room), sound
 * up to {@link #IGNORE_MARGIN} times as loud as that phrase is ignored, so it stops counting as speech and holding up
 * hands-free sending. That level fades (halving every {@link #IGNORE_HALF_LIFE_MILLIS}) in case the noise stops, is
 * only learnt from phrases long enough not to be a cough, and never rises past a share of the candidate's own speech.
 */
public class UtteranceDetector
{

    public static final int SAMPLE_RATE = SpeechToText.SAMPLE_RATE;
    public static final int FRAME_MILLIS = 20;
    public static final int FRAME_SAMPLES = SAMPLE_RATE * FRAME_MILLIS / 1000;

    /** Sound this long starts a phrase; shorter is a click. */
    public static final int START_FRAMES = frames(60);
    /** Kept from before the phrase was noticed, so its first sound isn't cut off. */
    public static final int PRE_ROLL_FRAMES = frames(300);
    /** A pause this long ends the phrase. */
    public static final int END_FRAMES = frames(900);
    /** Whisper works in 30 s windows: past LONG a short pause is enough to end the phrase, and MAX always does. */
    public static final int LONG_FRAMES = frames(20_000);
    public static final int LONG_END_FRAMES = frames(240);
    public static final int MAX_FRAMES = frames(28_000);
    /** A phrase with less sound than this is dropped: Whisper invents words for coughs and clicks. */
    public static final int MIN_VOICED_FRAMES = frames(160);

    /** Loudness (RMS, 0-1) that counts as speech: well above the background, and never below MIN_LEVEL. */
    public static final double MIN_LEVEL = 0.006;
    public static final double ABOVE_BACKGROUND = 3;
    public static final double MAX_BACKGROUND = 0.03;
    /** The background estimate drops to a quieter frame at once and rises slowly (doubling in about 5 s). */
    public static final double BACKGROUND_RISE = Math.pow(2, FRAME_MILLIS / 5000.0);

    public static final double IGNORE_MARGIN = 1.5;
    public static final int IGNORE_HALF_LIFE_MILLIS = 20_000;
    public static final double IGNORE_DECAY = Math.pow(2, -(double) FRAME_MILLIS / IGNORE_HALF_LIFE_MILLIS);
    public static final int MIN_IGNORED_FRAMES = frames(1000);
    public static final double IGNORE_SHARE_OF_SPEECH = 0.4;
    /** A phrase's loudness: this percentile of its frames, so its loud parts count, not its pauses. */
    public static final double PHRASE_LEVEL_PERCENTILE = 0.75;

    private float[] rest = new float[0];
    /** The phrase so far, or the last moments before one. */
    private final Deque<float[]> buffer = new ArrayDeque<>();
    private double background = MIN_LEVEL / ABOVE_BACKGROUND;
    private int loudRun;
    private int quietRun;
    private int voiced;
    private boolean inPhrase;
    /** Sound up to IGNORE_MARGIN times this loud isn't speech (learnt from {@link #notSpeech}); fades over time. */
    private double ignored;
    /** How loud the candidate's speech was ({@link #speech}); 0 until known. */
    private double speechLevel;

    private static int frames(int millis)
    {
        return Math.round((float) millis / FRAME_MILLIS);
    }

    /** Whether a phrase is being spoken (including the pause that may end it). */
    public boolean speaking()
    {
        return inPhrase;
    }

    /** Adds samples (-1 to 1); returns the phrases they completed. */
    public List<float[]> push(float[] samples)
    {
        float[] all = Arrays.copyOf(rest, rest.length + samples.length);
        System.arraycopy(samples, 0, all, rest.length, samples.length);
        List<float[]> done = new ArrayList<>();
        int at = 0;
        for (; at + FRAME_SAMPLES <= all.length; at += FRAME_SAMPLES)
        {
            float[] phrase = frame(Arrays.copyOfRange(all, at, at + FRAME_SAMPLES));
            if (phrase != null)
            {
                done.add(phrase);
            }
        }
        rest = Arrays.copyOfRange(all, at, all.length);
        return done;
    }

    /** The voice detector found speech in {@code phrase}: remember how loud the candidate speaks. */
    public void speech(float[] phrase)
    {
        speechLevel = phraseLevel(phrase);
        ignored = Math.min(ignored, speechLevel * IGNORE_SHARE_OF_SPEECH);
    }

    /** The voice detector found no speech in {@code phrase} (music, a TV): ignore sound about that loud for a while. */
    public void notSpeech(float[] phrase)
    {
        if (phrase.length < MIN_IGNORED_FRAMES * FRAME_SAMPLES)
        {
            return;
        }
        double level = phraseLevel(phrase);
        if (speechLevel > 0)
        {
            level = Math.min(level, speechLevel * IGNORE_SHARE_OF_SPEECH);
        }
        ignored = Math.max(ignored, level);
    }

    /** Ends the phrase being spoken, if any, and returns it; null when there is none or it was too short. */
    public float[] flush()
    {
        return inPhrase ? finishPhrase() : null;
    }

    /** How loud a phrase is where it is loud (RMS, 0-1). */
    public static double phraseLevel(float[] phrase)
    {
        int count = phrase.length / FRAME_SAMPLES;
        if (count == 0)
        {
            return 0;
        }
        double[] levels = new double[count];
        for (int i = 0; i < count; i++)
        {
            levels[i] = rms(phrase, i * FRAME_SAMPLES, FRAME_SAMPLES);
        }
        Arrays.sort(levels);
        return levels[Math.min(count - 1, (int) Math.floor(count * PHRASE_LEVEL_PERCENTILE))];
    }

    private static double rms(float[] samples, int from, int length)
    {
        double sum = 0;
        for (int i = from; i < from + length; i++)
        {
            sum += samples[i] * samples[i];
        }
        return Math.sqrt(sum / length);
    }

    private float[] frame(float[] frame)
    {
        double level = rms(frame, 0, frame.length);
        boolean loud = level > Math.max(MIN_LEVEL, Math.max(background * ABOVE_BACKGROUND, ignored * IGNORE_MARGIN));
        ignored *= IGNORE_DECAY;
        background = Math.min(MAX_BACKGROUND, Math.min(level, background * BACKGROUND_RISE));
        // Digital silence would leave nothing to rise from.
        background = Math.max(background, MIN_LEVEL / 10);

        buffer.addLast(frame);
        loudRun = loud ? loudRun + 1 : 0;
        quietRun = loud ? 0 : quietRun + 1;

        if (!inPhrase)
        {
            if (loudRun >= START_FRAMES)
            {
                inPhrase = true;
                voiced = loudRun;
            }
            else if (buffer.size() > PRE_ROLL_FRAMES)
            {
                buffer.removeFirst();
            }
            return null;
        }
        if (loud)
        {
            voiced++;
        }
        int pause = buffer.size() >= LONG_FRAMES ? LONG_END_FRAMES : END_FRAMES;
        return quietRun >= pause || buffer.size() >= MAX_FRAMES ? finishPhrase() : null;
    }

    private float[] finishPhrase()
    {
        float[] phrase = null;
        if (voiced >= MIN_VOICED_FRAMES)
        {
            phrase = new float[buffer.size() * FRAME_SAMPLES];
            int at = 0;
            for (float[] f : buffer)
            {
                System.arraycopy(f, 0, phrase, at, f.length);
                at += f.length;
            }
        }
        buffer.clear();
        inPhrase = false;
        loudRun = 0;
        quietRun = 0;
        voiced = 0;
        return phrase;
    }
}
