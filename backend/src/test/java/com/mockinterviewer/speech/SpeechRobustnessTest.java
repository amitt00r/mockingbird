package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.mockinterviewer.speech.PhraseRecognition.Transcriber;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Dictation from microphone audio to text with the real voice detector and speaker model, and a stand-in for Whisper
 * that records what it is sent and invents text for it, as the real one does for noise.
 */
class SpeechRobustnessTest
{

    private static final SpeakerMatcher SPEAKERS = Recordings.speakers();
    private static final PhraseDictation DICTATION =
            Recordings.dictation(SPEAKERS);
    private static final VoiceCheck CHECK = new VoiceCheck(true, 0.65, 4);
    private static final VoiceCheck NO_CHECK = new VoiceCheck(false, 0.65, 4);
    private static final int BLOCK_BYTES = 3_200;
    private static final String QUESTION = "How would you design a rate limiter for a public API?";

    /** Audio sent to Whisper. */
    private final List<byte[]> sent = new CopyOnWriteArrayList<>();

    static Stream<Arguments> noises()
    {
        return Stream.of(Arguments.of("silence", new float[Recordings.RATE * 8]),
                Arguments.of("quiet room", Recordings.room(8)),
                Arguments.of("hiss", Recordings.join(Recordings.room(1), Recordings.hiss(6, 0.05), Recordings.room(1.5))),
                Arguments.of("surging fan", Recordings.fan(8)),
                Arguments.of("typing", Recordings.typing(8)),
                Arguments.of("music", Recordings.music(8)),
                Arguments.of("coughs", Recordings.coughs(8)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noises")
    void noiseNeverReachesWhisperOrProducesText(String name, float[] noise)
    {
        assertThat(dictate(noise, CHECK, null, "Thank you.")).isEmpty();
        assertThat(sent).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noises")
    void textInventedForNoiseIsDroppedEvenWithoutTheVoiceDetector(String name, float[] noise)
    {
        assertThat(dictate(noise, NO_CHECK, null, QUESTION)).isEmpty();
        assertThat(dictate(noise, NO_CHECK, null, "Thanks for watching!")).isEmpty();
    }

    @Test
    void realSpeechIsSentWholeAndItsTextKept()
    {
        float[] speech = Recordings.candidate();
        assertThat(dictate(inRoom(speech), CHECK, null, "He eats and sleeps.")).containsExactly("He eats and sleeps.");
        assertThat(seconds(sent.getFirst())).isBetween(seconds(speech) * 0.75, seconds(speech) + 0.5);
    }

    @Test
    void quietSpeechAndSpeechOverAFanAreStillHeard()
    {
        assertThat(dictate(inRoom(Recordings.louder(Recordings.candidate(), 0.2)), CHECK, null, "Said."))
                .first().asString().startsWith("Said");
        assertThat(dictate(Recordings.mix(inRoom(Recordings.candidate()), Recordings.fan(2)), CHECK, null, "Said."))
                .first().asString().startsWith("Said");
    }

    @Test
    void aDistantVoiceIsIgnoredOnceTheCandidateHasSpoken()
    {
        float[] tv = Recordings.louder(Recordings.someoneElse(), 0.12);
        assertThat(dictate(Recordings.join(inRoom(Recordings.candidate()), inRoom(tv)), CHECK, null, "Said."))
                .containsExactly("Said.");
    }

    @Test
    void theCandidateIsHeardAgainAfterADistantVoice()
    {
        float[] tv = Recordings.louder(Recordings.someoneElse(), 0.12);
        assertThat(dictate(Recordings.join(inRoom(Recordings.candidate()), inRoom(tv), inRoom(Recordings.candidate())),
                CHECK, null, "Said.")).containsExactly("Said.", "Said.");
    }

    @Test
    void withAProfileOnlyTheEnrolledVoiceIsTranscribed()
    {
        assertThat(dictate(inRoom(Recordings.someoneElse()), CHECK, profile(), "Not me.")).isEmpty();
        assertThat(sent).isEmpty();
        assertThat(dictate(inRoom(Recordings.candidate()), CHECK, profile(), "Me.")).containsExactly("Me.");
    }

    @Test
    void withoutAProfileEveryoneNearbyIsHeard()
    {
        assertThat(dictate(inRoom(Recordings.someoneElse()), CHECK, null, "Anyone.")).containsExactly("Anyone.");
    }

    @Test
    void someoneCuttingInIsCutOutOfTheCandidatesPhrase()
    {
        float[] gap = Recordings.room(0.3);
        float[] mine = Recordings.candidate();
        float[] theirs = Recordings.someoneElse();
        dictate(inRoom(Recordings.join(mine, gap, theirs, gap, mine)), CHECK, profile(), "Me.");

        double total = sent.stream().mapToDouble(SpeechRobustnessTest::seconds).sum();
        assertThat(total).isBetween(2 * seconds(mine) * 0.75, 2 * seconds(mine) + 1);
        sent.forEach(pcm -> assertThat(profile().similarity(SPEAKERS.embedding(PhraseRecognition.toSamples(pcm))))
                .isGreaterThan(0.6));
    }

    @Test
    void theCandidatesWordsSurviveSomeoneTalkingQuietlyOverThem()
    {
        float[] mine = Recordings.candidate();
        dictate(inRoom(Recordings.mix(mine, Recordings.louder(Recordings.someoneElse(), 0.3))), CHECK, profile(), "Me.");
        assertThat(sent.stream().mapToDouble(SpeechRobustnessTest::seconds).sum()).isGreaterThan(seconds(mine) * 0.75);
    }

    private static VoiceProfile profile()
    {
        return VoiceProfile.average(Recordings.enrolment().stream().map(SPEAKERS::embedding).toList());
    }

    private static float[] inRoom(float[] speech)
    {
        return Recordings.join(Recordings.room(1), speech, Recordings.room(1.5));
    }

    private static double seconds(float[] samples)
    {
        return (double) samples.length / Recordings.RATE;
    }

    private static double seconds(byte[] pcm)
    {
        return (double) pcm.length / SpeechToText.BYTES_PER_SAMPLE / Recordings.RATE;
    }

    /** Streams the audio as the browser does; Whisper writes {@code text} with the prompt and nothing without it. */
    private List<String> dictate(float[] audio, VoiceCheck check, VoiceProfile profile, String text)
    {
        List<String> phrases = new CopyOnWriteArrayList<>();
        List<String> ended = new CopyOnWriteArrayList<>();
        sent.clear();
        Vocabulary vocabulary = new Vocabulary(List.of(List.of("Priya Sharma")), QUESTION);
        PhraseRecognition recognition = DICTATION.start(new Transcriber()
        {
            @Override
            public String transcribe(byte[] pcm, Vocabulary words)
            {
                sent.add(pcm);
                return words == Vocabulary.NONE ? "" : text;
            }

            @Override
            public String prompt(Vocabulary words)
            {
                return words.whisperPrompt();
            }
        }, check, profile, vocabulary, new SpeechToText.Events()
        {
            @Override
            public void partial(String status)
            {
            }

            @Override
            public void phrase(String phrase)
            {
                phrases.add(phrase);
            }

            @Override
            public void failed(String message)
            {
                ended.add(message);
            }

            @Override
            public void finished()
            {
                ended.add("finished");
            }
        });
        byte[] pcm = PhraseRecognition.toPcm(audio);
        // Waits for each phrase as it completes, as in real time: what is learnt from one phrase is there for the next.
        for (int at = 0; at < pcm.length; at += BLOCK_BYTES)
        {
            recognition.audio(Arrays.copyOfRange(pcm, at, Math.min(pcm.length, at + BLOCK_BYTES)));
            await().pollInterval(Duration.ofMillis(2)).atMost(Duration.ofSeconds(20)).until(recognition::idle);
        }
        recognition.finish();
        await().pollInterval(Duration.ofMillis(5)).atMost(Duration.ofSeconds(20)).until(() -> !ended.isEmpty());
        assertThat(ended).containsExactly("finished");
        return phrases;
    }
}
