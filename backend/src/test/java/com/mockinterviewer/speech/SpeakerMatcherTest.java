package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.mockinterviewer.config.VoiceProfileProperties;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Runs the real speaker model on two real voices. */
class SpeakerMatcherTest
{

    private static final int KALDI_FRAMES = 474;
    private static final int[] KALDI_BINS = {0, 20, 40, 79};
    private static final float[] KALDI_FRAME_200 = {-2.487f, -2.090f, -0.020f, -1.865f};

    private final SpeakerMatcher matcher = new SpeakerMatcher(new VoiceProfileProperties(0.35));

    @Test
    void oneVoiceIsAlikeAndTwoAreNot()
    {
        VoiceProfile profile = VoiceProfile.average(Recordings.enrolment().stream().map(matcher::embedding).toList());
        assertThat(profile.similarity(matcher.embedding(Recordings.candidate()))).isGreaterThan(0.6);
        assertThat(profile.similarity(matcher.embedding(Recordings.someoneElse()))).isLessThan(0.25);
        // Loudness isn't part of a voice.
        assertThat(profile.similarity(matcher.embedding(Recordings.louder(Recordings.candidate(), 0.2)))).isGreaterThan(0.6);
    }

    @Test
    void aProfileSurvivesBeingStored()
    {
        VoiceProfile profile = VoiceProfile.average(Recordings.enrolment().stream().map(matcher::embedding).toList());
        VoiceProfile stored = VoiceProfile.fromBytes(profile.toBytes());
        assertThat(stored.embedding()).containsExactly(profile.embedding());
        assertThat(stored.similarity(profile.embedding())).isCloseTo(1, within(1e-4));
    }

    @Test
    void tooLittleAudioHasNoVoice()
    {
        assertThat(matcher.embedding(new float[100])).isNull();
    }

    @Test
    void aMomentaryWobbleIsNotAnotherPerson()
    {
        boolean[] mine = new boolean[60];
        Arrays.fill(mine, true);
        Arrays.fill(mine, 20, 25, false);
        Arrays.fill(mine, 40, 60, false);
        SpeakerMatcher.smooth(mine);
        assertThat(mine[22]).isTrue();
        assertThat(mine[45]).isFalse();
    }

    @Test
    void featuresMatchKaldis()
    {
        // kaldi-native-fbank on the same file: hamming window, 80 bins, no dither, mean removed.
        float[][] features = MelFilterbank.features(Recordings.voice("candidate-1"));
        assertThat(features).hasDimensions(KALDI_FRAMES, MelFilterbank.BINS);
        for (int i = 0; i < KALDI_BINS.length; i++)
        {
            assertThat(features[200][KALDI_BINS[i]]).isCloseTo(KALDI_FRAME_200[i], within(0.01f));
        }
    }
}
