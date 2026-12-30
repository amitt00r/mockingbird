package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Runs the real Silero model. */
class VoiceActivityDetectorTest
{

    private final VoiceActivityDetector detector = new VoiceActivityDetector();

    @Test
    void judgesEvery32MillisecondsIncludingAShortLastChunk()
    {
        float[] probabilities = detector.probabilities(pcm(new float[VoiceActivityDetector.CHUNK_SAMPLES * 3 + 10]));
        assertThat(probabilities).hasSize(4);
        for (float p : probabilities)
        {
            assertThat(p).isBetween(0f, 1f);
        }
    }

    @Test
    void findsNoSpeechInSilenceOrNoise()
    {
        assertThat(detector.speechIn(pcm(new float[16_000 * 3]), 0.5, 2.5, 0).spans()).isEmpty();
        Random random = new Random(7);
        float[] hiss = new float[16_000 * 3];
        for (int i = 0; i < hiss.length; i++)
        {
            hiss[i] = (float) random.nextGaussian() * 0.05f;
        }
        assertThat(detector.speechIn(pcm(hiss), 0.5, 2.5, 0).spans()).isEmpty();
        float[] clicks = new float[16_000 * 3];
        for (int i = 0; i < clicks.length; i += 2400)
        {
            for (int j = 0; j < 80 && i + j < clicks.length; j++)
            {
                clicks[i + j] = (float) random.nextGaussian() * 0.5f;
            }
        }
        assertThat(detector.speechIn(pcm(clicks), 0.5, 2.5, 0).spans()).isEmpty();
    }

    static byte[] pcm(float[] samples)
    {
        ByteBuffer bytes = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (float s : samples)
        {
            bytes.putShort((short) Math.round(Math.max(-1, Math.min(1, s)) * 32767));
        }
        return bytes.array();
    }
}
