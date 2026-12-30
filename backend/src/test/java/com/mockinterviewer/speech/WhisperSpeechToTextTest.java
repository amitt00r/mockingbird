package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import com.mockinterviewer.config.SpeechProperties.Whisper;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Whisper dictation from streamed audio: phrases cut at pauses, transcribed in order, statuses meanwhile. */
class WhisperSpeechToTextTest
{

    private static final int RATE = SpeechToText.SAMPLE_RATE;

    private ServerSocket server;

    /** What the recognition reported, in order: "partial:…", "final:…", "failed:…", "finished". */
    private final List<String> events = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startServer() throws IOException
    {
        server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
    }

    @AfterEach
    void stopServer() throws IOException
    {
        server.close();
    }

    @Test
    void transcribesEachPhraseInOrderAndFinishesAfterTheLastOne()
    {
        AtomicInteger calls = new AtomicInteger();
        List<String> prompts = new CopyOnWriteArrayList<>();
        Vocabulary vocabulary = new Vocabulary(List.of(List.of("Kafka")), "How would you shard it?");
        Recognition r = provider((pcm, prompt) ->
        {
            prompts.add(prompt);
            return calls.incrementAndGet() == 1 ? "First." : "Second.";
        }).start(vocabulary, events());

        r.audio(pcm(tone(600, 0.1)));
        r.audio(pcm(tone(1000, 0)));
        r.audio(pcm(tone(600, 0.1))); // still being spoken when the microphone closes
        r.finish();

        await().atMost(Duration.ofSeconds(5)).until(() -> events.contains("finished"));
        assertThat(finals()).containsExactly("First.", "Second.");
        assertThat(events.getLast()).isEqualTo("finished");
        assertThat(events.get(events.size() - 2)).isEqualTo("partial:");
        assertThat(events).contains("partial:" + PhraseRecognition.HEARING);
        assertThat(prompts).containsExactly("Kafka. How would you shard it?", "Kafka. First.");
    }

    @Test
    void cancellingDropsWhatIsNotTranscribedYet() throws InterruptedException
    {
        CountDownLatch release = new CountDownLatch(1);
        Recognition r = provider((pcm, prompt) ->
        {
            await().until(() -> release.getCount() == 0);
            return "Too late.";
        }).start(Vocabulary.NONE, events());

        r.audio(pcm(tone(600, 0.1)));
        r.audio(pcm(tone(1000, 0)));
        await().until(() -> events.contains("partial:" + PhraseRecognition.TRANSCRIBING));
        r.cancel();
        release.countDown();

        Thread.sleep(200);
        assertThat(finals()).isEmpty();
        assertThat(events).doesNotContain("finished");
    }

    @Test
    void reportsAWhisperFailureOnceAndStops()
    {
        Recognition r = provider((pcm, prompt) ->
        {
            throw new SpeechException("The Whisper server at tcp://x did not transcribe the audio");
        }).start(Vocabulary.NONE, events());

        r.audio(pcm(tone(600, 0.1)));
        r.audio(pcm(tone(1000, 0)));
        r.finish();

        await().until(() -> events.stream().anyMatch(e -> e.startsWith("failed:")));
        assertThat(events.stream().filter(e -> e.startsWith("failed:"))).hasSize(1)
                .first().asString().contains("did not transcribe");
        assertThat(events).doesNotContain("finished");
    }

    @Test
    void sendsNothingForSilence()
    {
        Recognition r = provider((pcm, prompt) -> "Thank you.").start(Vocabulary.NONE, events());

        r.audio(pcm(tone(3000, 0.001)));
        r.finish();

        await().until(() -> events.contains("finished"));
        assertThat(finals()).isEmpty();
    }

    @Test
    void saysWhetherTheServerIsThere() throws IOException
    {
        WhisperSpeechToText whisper = provider((pcm, prompt) -> "");
        assertThat(whisper.availability()).isEqualTo(Availability.READY);

        server.close();

        Availability down = whisper.availability();
        assertThat(down.enabled()).isFalse();
        assertThat(down.reason()).contains(url().toString());
    }

    @Test
    void saysWhenWhisperIsNotSetUp()
    {
        SpeechProperties props = props(URI.create(""));
        WhisperSpeechToText whisper = new WhisperSpeechToText(props, new WhisperClient(props, new ObjectMapper()),
                Recordings.dictation(Recordings.speakers()));

        assertThat(whisper.availability().reason()).contains("WHISPER_URL");
        assertThatThrownBy(() -> whisper.start(Vocabulary.NONE, events())).isInstanceOf(SpeechException.class);
    }

    @Test
    void convertsSamplesBothWays()
    {
        float[] samples = {0f, 0.5f, -0.5f, 1f, -1f};
        float[] back = PhraseRecognition.toSamples(PhraseRecognition.toPcm(samples));
        for (int i = 0; i < samples.length; i++)
        {
            assertThat(back[i]).isCloseTo(samples[i], within(0.001f));
        }
    }

    private interface Transcriber
    {
        String transcribe(byte[] pcm, String prompt);
    }

    private WhisperSpeechToText provider(Transcriber transcriber)
    {
        SpeechProperties props = props(url());
        WhisperClient client = new WhisperClient(props, new ObjectMapper())
        {
            @Override
            public String transcribe(byte[] pcm, String prompt)
            {
                return transcriber.transcribe(pcm, prompt);
            }
        };
        return new WhisperSpeechToText(props, client, Recordings.dictation(Recordings.speakers()));
    }

    private SpeechToText.Events events()
    {
        return new SpeechToText.Events()
        {
            @Override
            public void partial(String text)
            {
                events.add("partial:" + text);
            }

            @Override
            public void phrase(String text)
            {
                events.add("final:" + text);
            }

            @Override
            public void failed(String message)
            {
                events.add("failed:" + message);
            }

            @Override
            public void finished()
            {
                events.add("finished");
            }
        };
    }

    private List<String> finals()
    {
        return events.stream().filter(e -> e.startsWith("final:")).map(e -> e.substring("final:".length())).toList();
    }

    private URI url()
    {
        return URI.create("tcp://127.0.0.1:" + server.getLocalPort());
    }

    /** Without the voice detector: the tones aren't speech. */
    private static SpeechProperties props(URI url)
    {
        return new SpeechProperties("", "", SpeechToTextProvider.AZURE, TextToSpeechProvider.AZURE, new Whisper(url, "en", 5, false, 0.5, 2.5), null);
    }

    private static float[] tone(int ms, double amplitude)
    {
        float[] samples = new float[RATE * ms / 1000];
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * 200 * i / RATE));
        }
        return samples;
    }

    private static byte[] pcm(float[] samples)
    {
        return PhraseRecognition.toPcm(samples);
    }
}
