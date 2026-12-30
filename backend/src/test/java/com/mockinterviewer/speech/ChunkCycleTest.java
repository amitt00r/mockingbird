package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.mockinterviewer.config.DictationProperties;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/**
 * Listening while people keep talking, for an enrolled candidate: every few seconds what was heard is checked, dropped or
 * written, and listening goes on, with "Hearing you" shown only for the candidate. The real voice detector and speaker
 * model on real voices; Whisper is a stand-in that names whose voice it was sent.
 */
class ChunkCycleTest
{

    private static final int CHUNK_SECONDS = 5;
    private static final int BLOCK_BYTES = 3_200;
    private static final double BLOCK_SECONDS = 0.1;
    private static final SpeakerMatcher SPEAKERS = Recordings.speakers();
    private static final PhraseDictation DICTATION =
            Recordings.dictation(SPEAKERS);

    /** What the browser is shown and given, with when (seconds of audio). */
    private final List<Double> textAt = new CopyOnWriteArrayList<>();
    private final List<String> texts = new CopyOnWriteArrayList<>();
    private final List<String> statusEachBlock = new ArrayList<>();
    private volatile String status = "";
    private volatile double now;

    @Test
    void aChunkOfOnlyOtherPeopleIsDiscardedAndTheIndicatorClears()
    {
        listenTo(Recordings.join(Recordings.room(1), others(20)));

        assertThat(texts).isEmpty();
        // Taken for the candidate until the first chunk is checked, then not again however long they go on.
        assertThat(statusAt(2)).isEqualTo(PhraseRecognition.HEARING);
        assertThat(statusBetween(1 + CHUNK_SECONDS + 0.5, 21)).containsOnly("");
    }

    @Test
    void aChunkWithTheEnrolledSpeakerBecomesTextWhileOthersKeepTalking()
    {
        float[] mine = Recordings.candidate();
        double from = 1 + 10;
        double to = from + (double) mine.length / Recordings.RATE;
        listenTo(Recordings.join(Recordings.room(1), others(10), mine, others(12)));

        assertThat(texts).isNotEmpty().containsOnly("candidate");
        // Within a chunk or so of saying it, not when the others finally stop.
        assertThat(textAt.getLast()).isLessThan(to + CHUNK_SECONDS + 1);
        // Shown as heard while they speak, and back to listening after.
        assertThat(statusBetween(from + 2.5, to)).contains(PhraseRecognition.HEARING);
        assertThat(statusBetween(to + 2 * CHUNK_SECONDS + 0.5, to + 12)).containsOnly("");
    }

    @Test
    void theEnrolledSpeakerGetsTextEveryChunkWithoutPausing()
    {
        float[] mine = looped(Recordings.join(Recordings.voice("candidate-1"), Recordings.voice("candidate-2"),
                Recordings.voice("candidate-3")), 20);
        listenTo(Recordings.join(Recordings.room(1), mine, Recordings.room(1.5)));

        assertThat(texts).hasSizeGreaterThanOrEqualTo(4).containsOnly("candidate");
        assertThat(textAt.getFirst()).isLessThan(1 + CHUNK_SECONDS + 0.5);
        assertThat(status).isEmpty();
    }

    @Test
    void silenceSendsNothingAndShowsNothing()
    {
        listenTo(Recordings.room(3 * CHUNK_SECONDS));

        assertThat(texts).isEmpty();
        assertThat(statusEachBlock).containsOnly("");
    }

    @Test
    void theCandidateIsHeardAgainAfterSomeoneElseAndSilence()
    {
        listenTo(Recordings.join(Recordings.room(1), others(7), Recordings.room(6), Recordings.candidate(),
                Recordings.room(1.5)));

        assertThat(texts).isNotEmpty().containsOnly("candidate");
        assertThat(status).isEmpty();
    }

    @Test
    void refusesAChunkLengthThatCannotWork()
    {
        assertThatThrownBy(() -> new DictationProperties(0, 8, false, null)).hasMessageContaining("DICTATION_CHUNK_SECONDS");
        assertThatThrownBy(() -> new DictationProperties(9, 8, false, null)).hasMessageContaining("DICTATION_CHUNK_SECONDS");
    }

    /** Someone else talking without a pause long enough to end a phrase. */
    private static float[] others(double seconds)
    {
        return looped(Recordings.someoneElse(), seconds);
    }

    private static float[] looped(float[] speech, double seconds)
    {
        float[] out = new float[(int) (seconds * Recordings.RATE)];
        for (int i = 0; i < out.length; i++)
        {
            out[i] = speech[i % speech.length];
        }
        return out;
    }

    private String statusAt(double seconds)
    {
        return statusEachBlock.get((int) Math.round(seconds / BLOCK_SECONDS));
    }

    private List<String> statusBetween(double from, double to)
    {
        return statusEachBlock.subList((int) Math.round(from / BLOCK_SECONDS),
                Math.min(statusEachBlock.size(), (int) Math.round(to / BLOCK_SECONDS)));
    }

    /** Streams the audio as the browser does, letting each check finish, as there is time for between blocks. */
    private void listenTo(float[] audio)
    {
        PhraseRecognition recognition = DICTATION.start((pcm, words) ->
                profile().similarity(SPEAKERS.embedding(PhraseRecognition.toSamples(pcm))) > 0.35 ? "candidate" : "other",
                new VoiceCheck(true, 0.65, 4), profile(), Vocabulary.NONE, new SpeechToText.Events()
                {
                    @Override
                    public void partial(String text)
                    {
                        status = text;
                    }

                    @Override
                    public void phrase(String text)
                    {
                        texts.add(text);
                        textAt.add(now);
                    }

                    @Override
                    public void failed(String message)
                    {
                        texts.add("failed: " + message);
                    }

                    @Override
                    public void finished()
                    {
                    }
                });
        byte[] pcm = PhraseRecognition.toPcm(audio);
        for (int at = 0; at < pcm.length; at += BLOCK_BYTES)
        {
            now = at / (double) BLOCK_BYTES * BLOCK_SECONDS;
            recognition.audio(Arrays.copyOfRange(pcm, at, Math.min(pcm.length, at + BLOCK_BYTES)));
            await().pollInterval(Duration.ofMillis(2)).pollDelay(Duration.ZERO).atMost(Duration.ofSeconds(20))
                    .until(recognition::idle);
            statusEachBlock.add(status);
        }
        recognition.cancel();
    }

    /** Made per test, not as a constant, so that without the recordings the tests are skipped rather than failing to load. */
    private static VoiceProfile profile()
    {
        return VoiceProfile.average(Recordings.enrolment().stream().map(SPEAKERS::embedding).toList());
    }
}
