package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.Parakeet;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Parakeet in its own container, faked here by a local HTTP server speaking the same API. */
class ParakeetSpeechToTextTest
{

    private static final int RATE = SpeechToText.SAMPLE_RATE;

    private final ObjectMapper json = new ObjectMapper();
    /** Every transcription request's body and headers, in order. */
    private final List<byte[]> bodies = new CopyOnWriteArrayList<>();
    private final Map<String, String> headers = new ConcurrentHashMap<>();
    private final List<String> events = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private int readyStatus = 200;
    private int transcribeStatus = 200;
    private String transcript = "{\"text\": \" I would use a hash map. \", \"usage\": {\"type\": \"duration\"}}";

    @BeforeEach
    void startServer() throws IOException
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(ParakeetClient.READY_PATH, exchange -> reply(exchange, readyStatus, "{}"));
        server.createContext(ParakeetClient.TRANSCRIBE_PATH, exchange ->
        {
            bodies.add(exchange.getRequestBody().readAllBytes());
            headers.put("content-type", exchange.getRequestHeaders().getFirst("Content-Type"));
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth != null)
            {
                headers.put("authorization", auth);
            }
            reply(exchange, transcribeStatus, transcript);
        });
        server.start();
    }

    @AfterEach
    void stopServer()
    {
        server.stop(0);
    }

    @Test
    void sendsEachPhraseAsAWavFileWithTheLanguageAndModel()
    {
        Recognition r = provider(settings("en-US", "parakeet-tdt-0.6b-v3", "secret")).start(Vocabulary.NONE, events());

        r.audio(PhraseRecognition.toPcm(tone(600, 0.1)));
        r.audio(PhraseRecognition.toPcm(tone(1000, 0)));
        r.finish();

        await().until(() -> events.contains("finished"));
        assertThat(events).contains("final:I would use a hash map.");
        assertThat(bodies).hasSize(1);
        String body = new String(bodies.getFirst(), StandardCharsets.ISO_8859_1);
        assertThat(body).contains("name=\"language\"\r\n\r\nen-US\r\n", "name=\"model\"\r\n\r\nparakeet-tdt-0.6b-v3\r\n",
                "name=\"response_format\"\r\n\r\njson\r\n", "filename=\"phrase.wav\"", "Content-Type: audio/wav",
                "RIFF", "WAVEfmt ");
        assertThat(headers.get("content-type")).startsWith("multipart/form-data; boundary=");
        assertThat(headers.get("authorization")).isEqualTo("Bearer secret");
    }

    @Test
    void leavesOutWhatIsNotSet()
    {
        Recognition r = provider(settings("", null, null)).start(Vocabulary.NONE, events());

        r.audio(PhraseRecognition.toPcm(tone(600, 0.1)));
        r.finish();

        await().until(() -> events.contains("finished"));
        String body = new String(bodies.getFirst(), StandardCharsets.ISO_8859_1);
        assertThat(body).doesNotContain("name=\"language\"", "name=\"model\"");
        assertThat(headers).doesNotContainKey("authorization");
    }

    @Test
    void reportsTheServersReasonWhenItFails()
    {
        transcribeStatus = 400;
        transcript = "{\"detail\": \"Unsupported language: xx\"}";
        Recognition r = provider(settings("xx", null, null)).start(Vocabulary.NONE, events());

        r.audio(PhraseRecognition.toPcm(tone(600, 0.1)));
        r.finish();

        await().until(() -> events.stream().anyMatch(e -> e.startsWith("failed:")));
        assertThat(events).anyMatch(e -> e.contains("HTTP 400: Unsupported language: xx"));
    }

    @Test
    void saysWhetherTheServerIsReady()
    {
        ParakeetSpeechToText parakeet = provider(settings("en", null, null));
        assertThat(parakeet.availability()).isEqualTo(Availability.READY);

        readyStatus = 503;
        assertThat(parakeet.availability().reason()).contains("still loading its model");

        server.stop(0);
        assertThat(parakeet.availability().reason()).contains("no Parakeet server answers");
    }

    @Test
    void fallsBackToTheCommunityServersHealthCheck() throws IOException
    {
        server.removeContext(ParakeetClient.READY_PATH);
        server.createContext(ParakeetClient.HEALTH_PATH, exchange -> reply(exchange, 200, "{\"status\":\"ok\"}"));

        assertThat(provider(settings("en", null, null)).availability()).isEqualTo(Availability.READY);
    }

    @Test
    void requiresAnHttpUrlOnlyWhenParakeetIsTheDefault()
    {
        Parakeet bad = new Parakeet(URI.create("tcp://localhost:5092"), "en", null, null, 5, false, 0.5, 2.5);
        assertThatThrownBy(() -> new SpeechProperties("", "", SpeechToTextProvider.PARAKEET,
                TextToSpeechProvider.AZURE, null, bad)).hasMessageContaining("PARAKEET_URL");
        SpeechProperties props = new SpeechProperties("", "", SpeechToTextProvider.AZURE, TextToSpeechProvider.AZURE,
                null, bad);
        assertThat(new ParakeetSpeechToText(props, new ParakeetClient(props, json), Recordings.dictation(Recordings.speakers()))
                .availability().reason()).contains("PARAKEET_URL");
    }

    @Test
    void writesAValidWavHeader()
    {
        byte[] wav = ParakeetClient.wav(new byte[3200]);
        assertThat(wav).hasSize(44 + 3200);
        assertThat(new String(wav, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(java.nio.ByteBuffer.wrap(wav, 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt())
                .isEqualTo(RATE);
        assertThat(java.nio.ByteBuffer.wrap(wav, 40, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt())
                .isEqualTo(3200);
    }

    /** Without the voice detector: the tones aren't speech. */
    private Parakeet settings(String language, String model, String apiKey)
    {
        return new Parakeet(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), language, model, apiKey,
                5, false, 0.5, 2.5);
    }

    private ParakeetSpeechToText provider(Parakeet settings)
    {
        SpeechProperties props = new SpeechProperties("", "", SpeechToTextProvider.AZURE, TextToSpeechProvider.AZURE,
                null, settings);
        return new ParakeetSpeechToText(props, new ParakeetClient(props, json), Recordings.dictation(Recordings.speakers()));
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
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

    private static float[] tone(int ms, double amplitude)
    {
        float[] samples = new float[RATE * ms / 1000];
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * 200 * i / RATE));
        }
        return samples;
    }
}
