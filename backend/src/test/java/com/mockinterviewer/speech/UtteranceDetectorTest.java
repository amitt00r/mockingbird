package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class UtteranceDetectorTest
{

    private static final int RATE = UtteranceDetector.SAMPLE_RATE;

    /** {@code ms} of a 200 Hz tone at {@code amplitude} (0 = digital silence). */
    private static float[] tone(int ms, double amplitude)
    {
        float[] samples = new float[RATE * ms / 1000];
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * 200 * i / RATE));
        }
        return samples;
    }

    private static double ms(float[] samples)
    {
        return samples.length * 1000.0 / RATE;
    }

    private static List<float[]> push(UtteranceDetector d, float[]... parts)
    {
        List<float[]> phrases = new ArrayList<>();
        for (float[] part : parts)
        {
            phrases.addAll(d.push(part));
        }
        return phrases;
    }

    /** Music from another room: loud beats with short dips, which keep the background estimate low. */
    private static List<float[]> music(UtteranceDetector d, int seconds)
    {
        List<float[]> phrases = new ArrayList<>();
        for (int i = 0; i < seconds * 2; i++)
        {
            phrases.addAll(push(d, tone(400, 0.04), tone(100, 0.002)));
        }
        return phrases;
    }

    @Test
    void returnsAPhraseOnceItIsFollowedByAPauseWithALittleAudioFromBeforeIt()
    {
        UtteranceDetector d = new UtteranceDetector();
        assertThat(d.push(tone(1000, 0.001))).isEmpty();
        assertThat(d.push(tone(1500, 0.1))).isEmpty();
        assertThat(d.speaking()).isTrue();
        List<float[]> phrases = d.push(tone(1500, 0.001));
        assertThat(phrases).hasSize(1);
        assertThat(ms(phrases.getFirst())).isBetween(1500.0 + 900, 1500.0 + 900 + 400);
        assertThat(d.speaking()).isFalse();
    }

    @Test
    void keepsShortPausesInsideAPhrase()
    {
        UtteranceDetector d = new UtteranceDetector();
        assertThat(push(d, tone(600, 0.1), tone(500, 0), tone(600, 0.1), tone(1000, 0))).hasSize(1);
    }

    @Test
    void worksTheSameWhateverTheBlockSize()
    {
        UtteranceDetector d = new UtteranceDetector();
        List<float[]> phrases = new ArrayList<>();
        for (float[] t : List.of(tone(500, 0), tone(1000, 0.1), tone(1200, 0)))
        {
            for (int i = 0; i < t.length; i += 683)
            {
                phrases.addAll(d.push(Arrays.copyOfRange(t, i, Math.min(t.length, i + 683))));
            }
        }
        assertThat(phrases).hasSize(1);
    }

    @Test
    void ignoresClicksAndQuietBackground()
    {
        UtteranceDetector d = new UtteranceDetector();
        assertThat(push(d, tone(500, 0.001), tone(40, 0.5), tone(1000, 0.001), tone(100, 0.5), tone(1500, 0.001)))
                .isEmpty();
        assertThat(d.flush()).isNull();
    }

    @Test
    void getsUsedToSteadyNoiseAndStillHearsSpeechOverIt()
    {
        UtteranceDetector d = new UtteranceDetector();
        d.push(tone(28_000, 0.02));
        assertThat(d.push(tone(5000, 0.02))).isEmpty();
        assertThat(d.speaking()).isFalse();
        d.push(tone(500, 0.2));
        assertThat(d.speaking()).isTrue();
    }

    @Test
    void cutsSpeechThatNeverPausesBeforeWhispersWindow()
    {
        UtteranceDetector d = new UtteranceDetector();
        List<float[]> phrases = new ArrayList<>();
        for (int i = 0; i < 100; i++) // syllables: short dips keep the background estimate low
        {
            phrases.addAll(push(d, tone(400, 0.1), tone(100, 0.001)));
        }
        assertThat(phrases).isNotEmpty();
        assertThat(phrases).allSatisfy(p -> assertThat(ms(p)).isLessThanOrEqualTo(28_000));
    }

    @Test
    void flushesAPhraseStillBeingSpoken()
    {
        UtteranceDetector d = new UtteranceDetector();
        d.push(tone(800, 0.1));
        assertThat(ms(d.flush())).isEqualTo(800);
        assertThat(d.flush()).isNull();
    }

    @Test
    void ignoresSoundAsLoudAsAPhraseWithNoSpeechButStillHearsTheCandidate()
    {
        UtteranceDetector d = new UtteranceDetector();
        List<float[]> first = new ArrayList<>(music(d, 3));
        first.addAll(d.push(tone(1200, 0.002)));
        assertThat(first).isNotEmpty();
        first.forEach(d::notSpeech);

        List<float[]> again = new ArrayList<>(music(d, 5));
        again.addAll(d.push(tone(1200, 0.002)));
        assertThat(again).isEmpty();
        assertThat(d.speaking()).isFalse();

        // The candidate, close to the microphone.
        assertThat(push(d, tone(800, 0.3), tone(1200, 0.002))).hasSize(1);
    }

    @Test
    void forgetsTheNoiseLevelOverTimeAndNeverLearnsOneNearTheCandidatesOwnSpeech()
    {
        UtteranceDetector d = new UtteranceDetector();
        d.speech(push(d, tone(800, 0.1), tone(1200, 0.002)).getFirst());
        // A long loud rejected phrase (say, a cough fit) only raises the level to a share of the candidate's.
        d.notSpeech(tone(1500, 0.5));
        assertThat(push(d, tone(800, 0.1), tone(1200, 0.002))).hasSize(1);

        UtteranceDetector later = new UtteranceDetector();
        later.notSpeech(tone(1500, 0.04));
        List<float[]> ignored = new ArrayList<>(music(later, 2));
        ignored.addAll(later.push(tone(1200, 0.002)));
        assertThat(ignored).isEmpty();
        later.push(tone(90_000, 0)); // a minute and a half of quiet
        List<float[]> heard = new ArrayList<>(music(later, 3));
        heard.addAll(later.push(tone(1200, 0.002)));
        assertThat(heard).isNotEmpty();
    }

    @Test
    void learnsNothingFromAShortPhrase()
    {
        UtteranceDetector d = new UtteranceDetector();
        d.notSpeech(tone(500, 0.3));
        assertThat(push(d, tone(800, 0.1), tone(1200, 0.002))).hasSize(1);
    }
}
