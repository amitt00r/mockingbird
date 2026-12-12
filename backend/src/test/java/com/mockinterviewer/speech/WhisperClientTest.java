package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.common.BadRequestException;
import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.Whisper;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Talks to a fake Wyoming server on a local socket. */
class WhisperClientTest
{

    private final ObjectMapper json = new ObjectMapper();

    private ServerSocket server;

    /** What the fake server received. */
    private record Received(List<String> types, JsonNode transcribe, JsonNode audioFormat, byte[] audio)
    {
    }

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
    void sendsTheAudioInChunksAndReturnsTheTranscript() throws Exception
    {
        byte[] audio = new byte[WhisperClient.CHUNK_BYTES * 2 + 100];
        new Random(1).nextBytes(audio);
        byte[] data = "{\"text\": \" Sí, a hash map. \"}".getBytes(StandardCharsets.UTF_8);
        CompletableFuture<Received> received = serve("{\"type\":\"transcript-chunk\",\"data\":{\"text\":\"Sí\"}}\n"
                + "{\"type\":\"transcript\",\"data_length\":" + data.length + "}\n"
                + new String(data, StandardCharsets.UTF_8));

        assertThat(client().transcribe(audio, "Kafka, Redis. How would you shard it?")).isEqualTo("Sí, a hash map.");

        Received r = received.get();
        assertThat(r.types()).containsExactly(
                "transcribe", "audio-start", "audio-chunk", "audio-chunk", "audio-chunk", "audio-stop");
        assertThat(r.transcribe().path("language").asText()).isEqualTo("en");
        assertThat(r.transcribe().path("context").path("initial_prompt").asText())
                .isEqualTo("Kafka, Redis. How would you shard it?");
        assertThat(r.audioFormat()).isEqualTo(json.readTree("{\"rate\":16000,\"width\":2,\"channels\":1}"));
        assertThat(r.audio()).isEqualTo(audio);
    }

    @Test
    void reportsAServerThatClosesWithoutATranscript()
    {
        serve("");

        assertThatThrownBy(() -> client().transcribe(new byte[320], null))
                .isInstanceOf(WhisperException.class)
                .hasMessageContaining(url().toString())
                .hasMessageContaining("without a transcript");
    }

    @Test
    void reportsTheServersOwnError()
    {
        serve("{\"type\":\"error\",\"data\":{\"text\":\"model not loaded\"}}\n");

        assertThatThrownBy(() -> client().transcribe(new byte[320], null))
                .isInstanceOf(WhisperException.class)
                .hasMessageContaining("model not loaded");
    }

    @Test
    void saysWhetherTheServerIsThere() throws IOException
    {
        SpeechController controller = controller(props(SpeechToTextProvider.WHISPER, url()));
        assertThat(controller.speechToText(null))
                .isEqualTo(new SpeechController.SpeechToText(SpeechToTextProvider.WHISPER, true, null));

        server.close();

        SpeechController.SpeechToText down = controller.speechToText(null);
        assertThat(down.available()).isFalse();
        assertThat(down.reason()).contains(url().toString());
    }

    @Test
    void theBrowsersChoiceOverridesTheDefault()
    {
        SpeechController controller = controller(props(SpeechToTextProvider.AZURE, url()));

        assertThat(controller.speechToText(null).provider()).isEqualTo(SpeechToTextProvider.AZURE);
        assertThat(controller.speechToText(SpeechToTextProvider.WHISPER))
                .isEqualTo(new SpeechController.SpeechToText(SpeechToTextProvider.WHISPER, true, null));

        SpeechController noUrl = controller(props(SpeechToTextProvider.AZURE, URI.create("")));
        assertThat(noUrl.speechToText(SpeechToTextProvider.WHISPER).available()).isFalse();
        assertThat(noUrl.speechToText(SpeechToTextProvider.WHISPER).reason()).contains("WHISPER_URL");
    }

    @Test
    void refusesAudioWhenWhisperIsNotSetUpOrThePhraseIsNotUsable()
    {
        assertThatThrownBy(() -> controller(props(SpeechToTextProvider.AZURE, URI.create("")))
                .transcribe(new byte[320], null, null, null))
                .isInstanceOf(BadRequestException.class);
        SpeechController controller = controller(props(SpeechToTextProvider.WHISPER, url()));
        assertThatThrownBy(() -> controller.transcribe(new byte[321], null, null, null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> controller.transcribe(new byte[SpeechController.MAX_PHRASE_BYTES + 2], null, null, null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void requiresAUsableUrlOnlyWhenWhisperIsTheDefault()
    {
        for (String bad : List.of("http://localhost:10300", "tcp://localhost", "localhost:10300", ""))
        {
            assertThatThrownBy(() -> props(SpeechToTextProvider.WHISPER, URI.create(bad)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("WHISPER_URL");
            assertThat(props(SpeechToTextProvider.AZURE, URI.create(bad))).isNotNull();
        }
    }

    private URI url()
    {
        return URI.create("tcp://127.0.0.1:" + server.getLocalPort());
    }

    private static SpeechProperties props(SpeechToTextProvider provider, URI url)
    {
        return new SpeechProperties("", "", provider, new Whisper(url, "en", 5, false, 0.5, 2.5));
    }

    private WhisperClient client()
    {
        return new WhisperClient(props(SpeechToTextProvider.WHISPER, url()), json);
    }

    private SpeechController controller(SpeechProperties props)
    {
        // Every request these tests send is refused before the vocabulary is needed.
        return new SpeechController(new SpeechTokenService(props, null, null), props, new WhisperClient(props, json),
                new VoiceActivityDetector(), null);
    }

    /** Accepts one connection, reads events up to audio-stop, then sends {@code reply} and closes. */
    private CompletableFuture<Received> serve(String reply)
    {
        return CompletableFuture.supplyAsync(() ->
        {
            try (Socket socket = server.accept())
            {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                List<String> types = new ArrayList<>();
                ByteArrayOutputStream audio = new ByteArrayOutputStream();
                JsonNode transcribe = null;
                JsonNode format = null;
                while (!types.contains("audio-stop"))
                {
                    ByteArrayOutputStream line = new ByteArrayOutputStream();
                    for (byte b = in.readByte(); b != '\n'; b = in.readByte())
                    {
                        line.write(b);
                    }
                    JsonNode header = json.readTree(line.toByteArray());
                    JsonNode data = json.readTree(in.readNBytes(header.path("data_length").asInt()));
                    audio.write(in.readNBytes(header.path("payload_length").asInt()));
                    types.add(header.path("type").asText());
                    switch (types.getLast())
                    {
                        case "transcribe" -> transcribe = data;
                        case "audio-chunk" -> format = data;
                        default ->
                        {
                        }
                    }
                }
                socket.getOutputStream().write(reply.getBytes(StandardCharsets.UTF_8));
                return new Received(types, transcribe, format, audio.toByteArray());
            }
            catch (IOException e)
            {
                throw new IllegalStateException(e);
            }
        });
    }
}
