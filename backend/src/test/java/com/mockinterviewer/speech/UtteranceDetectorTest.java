package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class UtteranceDetectorTest
{

    private static final int RATE = UtteranceDetector.SAMPLE_RATE;
    private static final int CHUNK_MILLIS = 5_000;
    private static final int MAX_MILLIS = 8_000;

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
            d.push(part).forEach(c -> phrases.add(c.samples()));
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
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        assertThat(d.push(tone(1000, 0.001))).isEmpty();
        assertThat(d.push(tone(1500, 0.1))).isEmpty();
        assertThat(d.speaking()).isTrue();
        List<float[]> phrases = push(d, tone(1500, 0.001));
        assertThat(phrases).hasSize(1);
        assertThat(ms(phrases.getFirst())).isBetween(1500.0 + 900, 1500.0 + 900 + 400);
        assertThat(d.speaking()).isFalse();
    }

    @Test
    void keepsShortPausesInsideAPhrase()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        assertThat(push(d, tone(600, 0.1), tone(500, 0), tone(600, 0.1), tone(1000, 0))).hasSize(1);
    }

    @Test
    void worksTheSameWhateverTheBlockSize()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        List<float[]> phrases = new ArrayList<>();
        for (float[] t : List.of(tone(500, 0), tone(1000, 0.1), tone(1200, 0)))
        {
            for (int i = 0; i < t.length; i += 683)
            {
                phrases.addAll(push(d, Arrays.copyOfRange(t, i, Math.min(t.length, i + 683))));
            }
        }
        assertThat(phrases).hasSize(1);
    }

    @Test
    void ignoresClicksAndQuietBackground()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        assertThat(push(d, tone(500, 0.001), tone(40, 0.5), tone(1000, 0.001), tone(100, 0.5), tone(1500, 0.001)))
                .isEmpty();
        assertThat(d.flush()).isNull();
    }

    @Test
    void getsUsedToSteadyNoiseAndStillHearsSpeechOverIt()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        d.push(tone(28_000, 0.02));
        assertThat(d.push(tone(5000, 0.02))).isEmpty();
        assertThat(d.speaking()).isFalse();
        d.push(tone(500, 0.2));
        assertThat(d.speaking()).isTrue();
    }

    /** Words with a gap too short to cut at. */
    private static float[] words(int seconds)
    {
        float[][] parts = new float[seconds * 4][];
        for (int i = 0; i < parts.length; i++)
        {
            parts[i] = i % 2 == 0 ? tone(420, 0.1) : tone(80, 0.001);
        }
        return Recordings.join(parts);
    }

    @Test
    void cutsAtTheShortPauseNearestToTheChunkLength()
    {
        // Pauses at 4 s and, in the second chunk, only 6.5 s after the first cut.
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        List<SpeechChunk> chunks = new ArrayList<>();
        for (float[] part : List.of(words(4), tone(240, 0.001), words(6), tone(240, 0.001), words(2), tone(1_000, 0)))
        {
            chunks.addAll(d.push(part));
        }
        assertThat(chunks).extracting(SpeechChunk::end).containsExactly(SpeechChunk.End.SHORT_PAUSE,
                SpeechChunk.End.SHORT_PAUSE, SpeechChunk.End.SILENCE);
        assertThat(chunks).noneMatch(SpeechChunk::repeats);
        assertThat(ms(chunks.get(0).samples())).isBetween(3_900.0, 4_240.0);
        assertThat(ms(chunks.get(1).samples())).isBetween(5_900.0, 6_500.0);
        assertThat(chunks.get(1).startMillis()).isEqualTo(Math.round(ms(chunks.get(0).samples())));
    }

    @Test
    void withoutAPauseCutsAtTheMaximumAndRepeatsTheLastSecond()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        List<SpeechChunk> chunks = new ArrayList<>(d.push(words(20)));
        chunks.add(d.flush());

        assertThat(chunks).extracting(SpeechChunk::end).containsExactly(SpeechChunk.End.MID_SPEECH,
                SpeechChunk.End.MID_SPEECH, SpeechChunk.End.SILENCE);
        assertThat(chunks).extracting(SpeechChunk::repeats).containsExactly(false, true, true);
        assertThat(chunks).extracting(SpeechChunk::startMillis).containsExactly(0L, 7_000L, 14_000L);
        float[] first = chunks.get(0).samples();
        assertThat(ms(first)).isEqualTo(MAX_MILLIS);
        assertThat(Arrays.copyOfRange(chunks.get(1).samples(), 0, RATE))
                .containsExactly(Arrays.copyOfRange(first, first.length - RATE, first.length));
        assertThat(chunks.getLast().startMillis() + ms(chunks.getLast().samples())).isEqualTo(20_000);
    }

    @Test
    void saysAPhraseIsOverEvenWhenOnlySilenceFollowsTheCut()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        List<SpeechChunk> chunks = d.push(Recordings.join(words(5), tone(3_000, 0)));
        assertThat(chunks).extracting(SpeechChunk::end).containsExactly(SpeechChunk.End.SHORT_PAUSE, SpeechChunk.End.SILENCE);
        assertThat(chunks.getLast().sound()).isFalse();
    }

    @Test
    void flushesAPhraseStillBeingSpoken()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        d.push(tone(800, 0.1));
        assertThat(ms(d.flush().samples())).isEqualTo(800);
        assertThat(d.flush()).isNull();
    }

    @Test
    void ignoresSoundAsLoudAsAPhraseWithNoSpeechButStillHearsTheCandidate()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        List<float[]> first = new ArrayList<>(music(d, 3));
        first.addAll(push(d, tone(1200, 0.002)));
        assertThat(first).isNotEmpty();
        first.forEach(d::notSpeech);

        List<float[]> again = new ArrayList<>(music(d, 5));
        again.addAll(push(d, tone(1200, 0.002)));
        assertThat(again).isEmpty();
        assertThat(d.speaking()).isFalse();

        // The candidate, close to the microphone.
        assertThat(push(d, tone(800, 0.3), tone(1200, 0.002))).hasSize(1);
    }

    @Test
    void forgetsTheNoiseLevelOverTimeAndNeverLearnsOneNearTheCandidatesOwnSpeech()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        d.speech(push(d, tone(800, 0.1), tone(1200, 0.002)).getFirst());
        // A long loud rejected phrase (say, a cough fit) only raises the level to a share of the candidate's.
        d.notSpeech(tone(1500, 0.5));
        assertThat(push(d, tone(800, 0.1), tone(1200, 0.002))).hasSize(1);

        UtteranceDetector later = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        later.notSpeech(tone(1500, 0.04));
        List<float[]> ignored = new ArrayList<>(music(later, 2));
        ignored.addAll(push(later, tone(1200, 0.002)));
        assertThat(ignored).isEmpty();
        later.push(tone(90_000, 0)); // a minute and a half of quiet
        List<float[]> heard = new ArrayList<>(music(later, 3));
        heard.addAll(push(later, tone(1200, 0.002)));
        assertThat(heard).isNotEmpty();
    }

    @Test
    void learnsNothingFromAShortPhrase()
    {
        UtteranceDetector d = new UtteranceDetector(CHUNK_MILLIS, MAX_MILLIS);
        d.notSpeech(tone(500, 0.3));
        assertThat(push(d, tone(800, 0.1), tone(1200, 0.002))).hasSize(1);
    }
}
