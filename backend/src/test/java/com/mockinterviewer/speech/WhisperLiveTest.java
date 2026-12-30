package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The same checks against a real Whisper server ({@code WHISPER_URL}, default localhost); skipped when none answers. */
class WhisperLiveTest
{

    private static final String QUESTION = "How would you design a rate limiter for a public API?";

    private final SpeechProperties props = props(true);
    private final WhisperClient client = new WhisperClient(props, new ObjectMapper());
    private final SpeakerMatcher speakers = Recordings.speakers();

    @BeforeEach
    void needsAServer()
    {
        assumeTrue(client.reachable());
    }

    @Test
    void writesWhatWasSaid()
    {
        assertThat(dictate(props, null, Recordings.candidate())).containsIgnoringCase("eats and sleeps very steadily");
    }

    @Test
    void writesNothingForNoise()
    {
        assertThat(dictate(props, null, Recordings.typing(4))).isEmpty();
        assertThat(dictate(props, null, Recordings.fan(4))).isEmpty();
    }

    @Test
    void doesNotWriteTheQuestionForNoiseEvenWithTheVoiceDetectorOff()
    {
        assertThat(dictate(props(false), null, Recordings.typing(4))).doesNotContainIgnoringCase("rate limiter");
        assertThat(dictate(props(false), null, Recordings.fan(4))).doesNotContainIgnoringCase("rate limiter");
    }

    @Test
    void writesOnlyTheEnrolledVoicesWords()
    {
        VoiceProfile profile = VoiceProfile.average(Recordings.enrolment().stream().map(speakers::embedding).toList());
        String text = dictate(props, profile, Recordings.join(Recordings.candidate(), Recordings.room(0.4),
                Recordings.someoneElse(), Recordings.room(0.4), Recordings.voice("candidate-4")));
        assertThat(text).containsIgnoringCase("sleeps very steadily").containsIgnoringCase("help your brother")
                .doesNotContainIgnoringCase("adventure");
    }

    private String dictate(SpeechProperties settings, VoiceProfile profile, float[] audio)
    {
        List<String> phrases = new CopyOnWriteArrayList<>();
        List<String> ended = new CopyOnWriteArrayList<>();
        Recognition recognition = new WhisperSpeechToText(settings, client,
                Recordings.dictation(speakers)).start(
                new Vocabulary(List.of(List.of("Priya Sharma")), QUESTION), profile, new SpeechToText.Events()
                {
                    @Override
                    public void partial(String text)
                    {
                    }

                    @Override
                    public void phrase(String text)
                    {
                        phrases.add(text);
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
        recognition.audio(PhraseRecognition.toPcm(Recordings.join(Recordings.room(1), audio, Recordings.room(1.5))));
        recognition.finish();
        await().atMost(Duration.ofSeconds(60)).until(() -> !ended.isEmpty());
        assertThat(ended).containsExactly("finished");
        return String.join(" ", phrases);
    }

    private static SpeechProperties props(boolean voiceDetection)
    {
        String url = System.getenv().getOrDefault("WHISPER_URL", "tcp://localhost:10300");
        return new SpeechProperties("", "", SpeechToTextProvider.AZURE, TextToSpeechProvider.AZURE,
                new SpeechProperties.Whisper(URI.create(url), "en", 60, voiceDetection, 0.65, 4), null);
    }
}
