package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpeechSpanTest
{

    private static final SpeechSpan.Settings SETTINGS = new SpeechSpan.Settings(0.5, 3, 2.5, 0);

    /** One level for every chunk. */
    private static float[] level(int chunks, float level)
    {
        float[] levels = new float[chunks];
        Arrays.fill(levels, level);
        return levels;
    }

    @Test
    void keepsAStretchOfSpeechAndPadsItOnEachSide()
    {
        float[] p = {0.1f, 0.1f, 0.1f, 0.9f, 0.8f, 0.4f, 0.7f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f};
        float[] levels = level(p.length, 0.01f);
        for (int i = 3; i <= 6; i++)
        {
            levels[i] = 0.2f;
        }
        // 0.4 is under the threshold but above the lower one, so the stretch goes on through it.
        assertThat(SpeechSpan.find(p, levels, SETTINGS)).containsExactly(new SpeechSpan(3, 7));
        assertThat(SpeechSpan.padded(List.of(new SpeechSpan(3, 7), new SpeechSpan(8, 9)), 1, 12))
                .containsExactly(new SpeechSpan(2, 10));
    }

    @Test
    void speechFarQuieterThanTheCandidatesIsNotTheirs()
    {
        float[] p = {0.9f, 0.9f, 0.9f, 0.9f, 0.1f, 0.1f, 0.1f, 0.9f, 0.9f, 0.9f, 0.9f};
        float[] levels = level(p.length, 0.2f);
        levels[7] = levels[8] = levels[9] = levels[10] = 0.01f;
        assertThat(SpeechSpan.find(p, levels, new SpeechSpan.Settings(0.5, 3, 0, 0.02)))
                .containsExactly(new SpeechSpan(0, 4));
    }

    @Test
    void clearSpeechCloseToTheMicrophoneIsKeptInANoisyRoom()
    {
        float[] p = {0.1f, 0.1f, 0.1f, 0.1f, 0.95f, 0.95f, 0.95f, 0.95f};
        float[] levels = level(p.length, 0.04f);
        levels[4] = levels[5] = levels[6] = levels[7] = 0.08f;
        assertThat(SpeechSpan.find(p, levels, SETTINGS)).containsExactly(new SpeechSpan(4, 8));
        p[5] = 0.6f; // not so sure: held to the usual margin
        p[6] = 0.6f;
        assertThat(SpeechSpan.find(p, levels, SETTINGS)).isEmpty();
    }

    @Test
    void scatteredSpeechyChunksNeverAddUpToSpeech()
    {
        float[] p = {0.9f, 0.1f, 0.1f, 0.1f, 0.9f, 0.1f, 0.1f, 0.1f, 0.9f, 0.9f, 0.1f, 0.1f, 0.1f, 0.9f};
        assertThat(SpeechSpan.find(p, level(p.length, 0.2f), SETTINGS)).isEmpty();
    }

    @Test
    void speechNoLouderThanTheBackgroundIsTheBackground()
    {
        // A voice across the room: as loud as the rest of the phrase.
        float[] p = {0.1f, 0.1f, 0.1f, 0.1f, 0.9f, 0.9f, 0.9f, 0.9f, 0.1f, 0.1f, 0.1f, 0.1f};
        float[] levels = level(p.length, 0.02f);
        levels[4] = levels[5] = levels[6] = levels[7] = 0.03f;
        assertThat(SpeechSpan.find(p, levels, SETTINGS)).isEmpty();
        // The candidate, close to the microphone.
        levels[4] = levels[5] = levels[6] = levels[7] = 0.2f;
        assertThat(SpeechSpan.find(p, levels, SETTINGS)).containsExactly(new SpeechSpan(4, 8));
    }

    @Test
    void withTooLittleBackgroundToJudgeOnlyTheModelDecides()
    {
        float[] p = {0.9f, 0.9f, 0.9f, 0.9f, 0.1f};
        assertThat(SpeechSpan.find(p, level(p.length, 0.02f), SETTINGS)).containsExactly(new SpeechSpan(0, 4));
        assertThat(SpeechSpan.find(new float[0], new float[0], SETTINGS)).isEmpty();
    }
}
