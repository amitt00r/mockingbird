package com.mockinterviewer.speech;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.DictationProperties;
import com.mockinterviewer.config.VoiceProfileProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Audio for the speech tests: two real voices ({@code test/resources/voices}) and made-up room noise. The voices are not
 * in the repository (that folder's README says how to get them); tests that need them are skipped without them.
 */
final class Recordings
{

    static final int RATE = SpeechToText.SAMPLE_RATE;
    static final int WAV_HEADER_BYTES = 44;
    static final double ROOM_LEVEL = 0.0008;

    private Recordings()
    {
    }

    /** Dictation as configured by default, keeping no log. */
    static PhraseDictation dictation(SpeakerMatcher speakers)
    {
        DictationProperties props = new DictationProperties(5, 8, false, null);
        return new PhraseDictation(props, new VoiceActivityDetector(), speakers, new DictationLog(props, new ObjectMapper()));
    }

    static SpeakerMatcher speakers()
    {
        return new SpeakerMatcher(new VoiceProfileProperties(0.35));
    }

    /** What the candidate reads when enrolling. */
    static List<float[]> enrolment()
    {
        return IntStream.rangeClosed(1, 4).mapToObj(i -> voice("candidate-" + i)).toList();
    }

    /** "He eats and sleeps very steadily, replied the new king." */
    static float[] candidate()
    {
        return voice("candidate-5");
    }

    /** "This change came about from an adventure we had together." */
    static float[] someoneElse()
    {
        return voice("other-1");
    }

    /** One of the real voices; skips the calling test when the recordings aren't there. */
    static float[] voice(String name)
    {
        try (InputStream in = Recordings.class.getResourceAsStream("/voices/" + name + ".wav"))
        {
            assumeTrue(in != null, "No voice recordings; see src/test/resources/voices/README.md");
            byte[] wav = in.readAllBytes();
            return PhraseRecognition.toSamples(Arrays.copyOfRange(wav, WAV_HEADER_BYTES, wav.length));
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    static float[] louder(float[] samples, double factor)
    {
        float[] out = new float[samples.length];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = (float) (samples[i] * factor);
        }
        return out;
    }

    static float[] join(float[]... parts)
    {
        float[] out = new float[Arrays.stream(parts).mapToInt(p -> p.length).sum()];
        int at = 0;
        for (float[] part : parts)
        {
            System.arraycopy(part, 0, out, at, part.length);
            at += part.length;
        }
        return out;
    }

    /** Both at once; {@code b} from the start of {@code a}, looped or cut to its length. */
    static float[] mix(float[] a, float[] b)
    {
        float[] out = a.clone();
        for (int i = 0; i < out.length; i++)
        {
            out[i] += b[i % b.length];
        }
        return out;
    }

    /** A quiet room: faint hiss. */
    static float[] room(double seconds)
    {
        return hiss(seconds, ROOM_LEVEL);
    }

    static float[] hiss(double seconds, double level)
    {
        Random random = new Random(7);
        float[] out = new float[(int) (seconds * RATE)];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = (float) (random.nextGaussian() * level);
        }
        return out;
    }

    /** A fan speeding up and slowing down every two seconds: low rumble. */
    static float[] fan(double seconds)
    {
        float[] white = hiss(seconds, 1);
        double rumble = 0;
        for (int i = 0; i < white.length; i++)
        {
            rumble = 0.98 * rumble + 0.02 * white[i];
            white[i] = (float) (rumble * (Math.sin(Math.PI * i / RATE) > 0 ? 0.6 : 0.05));
        }
        return white;
    }

    static float[] typing(double seconds)
    {
        Random random = new Random(3);
        float[] out = room(seconds);
        for (int at = RATE / 5; at + 800 < out.length; at += RATE / 10 + random.nextInt(RATE / 6))
        {
            for (int i = 0; i < 800; i++)
            {
                out[at + i] += (float) (random.nextGaussian() * 0.25 * Math.exp(-i / 120.0));
            }
        }
        return out;
    }

    /** Notes with overtones, one every 0.4 s. */
    static float[] music(double seconds)
    {
        double[] notes = {220, 262, 330, 392, 440, 392, 330, 262};
        float[] out = room(seconds);
        int length = RATE * 2 / 5;
        for (int i = 0; i < out.length; i++)
        {
            double t = (double) (i % length) / RATE;
            double fade = Math.sin(Math.PI * (i % length) / length);
            for (int h = 1; h < 6; h++)
            {
                out[i] += (float) (0.05 * fade / h * Math.sin(2 * Math.PI * notes[i / length % notes.length] * h * t));
            }
        }
        return out;
    }

    /** Bursts of breath-shaped noise. */
    static float[] coughs(double seconds)
    {
        float[] out = room(seconds);
        float[] noise = hiss(seconds, 0.3);
        for (int i = 0; i < out.length; i++)
        {
            double t = (double) (i % (3 * RATE)) / RATE - 1;
            out[i] += t > 0 && t < 0.35 ? (float) (noise[i] * Math.exp(-9 * t)) : 0;
        }
        return out;
    }
}
