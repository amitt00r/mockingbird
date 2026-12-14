package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.speech.SpeechService.DictationContext;
import com.mockinterviewer.speech.SpeechToText.Events;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

/** The browser's side of speech: dictation over the WebSocket, and spoken audio over HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:speechendpointstest;DB_CLOSE_DELAY=-1"
})
@RequiredArgsConstructor
class SpeechEndpointsTest
{

    private static final String APP_ORIGIN = "http://localhost:5173";

    private final ObjectMapper json;

    @MockitoBean
    private SpeechService speech;

    @LocalServerPort
    private int port;

    /** What the browser received. */
    private final List<JsonNode> received = new CopyOnWriteArrayList<>();
    private final AtomicReference<CloseStatus> closed = new AtomicReference<>();

    /** Passes audio on as one "phrase" per message, and finishes when asked. */
    private static final class EchoRecognition implements Recognition
    {

        private final Events events;
        private final ByteArrayOutputStream audio = new ByteArrayOutputStream();
        private final List<Vocabulary> vocabularies = new CopyOnWriteArrayList<>();
        private volatile boolean cancelled;

        EchoRecognition(Events events)
        {
            this.events = events;
        }

        @Override
        public void audio(byte[] pcm)
        {
            audio.writeBytes(pcm);
            events.partial("Hearing you");
            events.phrase(pcm.length + " bytes");
        }

        @Override
        public void vocabulary(Vocabulary vocabulary)
        {
            this.vocabularies.add(vocabulary);
        }

        @Override
        public void finish()
        {
            events.partial("");
            events.finished();
        }

        @Override
        public void cancel()
        {
            cancelled = true;
        }
    }

    @Test
    void streamsAudioToTheProviderAndItsTextBack() throws Exception
    {
        AtomicReference<EchoRecognition> recognition = new AtomicReference<>();
        when(speech.listen(eq(SpeechToTextProvider.WHISPER), any(), any())).thenAnswer(call ->
        {
            recognition.set(new EchoRecognition(call.getArgument(2)));
            return recognition.get();
        });

        WebSocketSession socket = connect("?provider=WHISPER&interviewId=7&roundType=CODING", APP_ORIGIN);
        await().until(() -> types().contains("ready"));
        socket.sendMessage(new BinaryMessage(ByteBuffer.wrap(new byte[3200])));
        Vocabulary design = new Vocabulary(List.of(List.of("Sharding")), null);
        when(speech.vocabulary(new DictationContext(7L, null, RoundType.SYSTEM_DESIGN))).thenReturn(design);
        socket.sendMessage(new TextMessage("{\"type\":\"context\",\"roundType\":\"SYSTEM_DESIGN\"}"));
        socket.sendMessage(new BinaryMessage(ByteBuffer.wrap(new byte[640])));
        socket.sendMessage(new TextMessage("{\"type\":\"stop\"}"));

        await().until(() -> closed.get() != null);
        assertThat(types()).containsExactly("ready", "partial", "final", "partial", "final", "partial", "done");
        assertThat(received.stream().filter(e -> e.path("type").asText().equals("final"))
                .map(e -> e.path("text").asText())).containsExactly("3200 bytes", "640 bytes");
        assertThat(recognition.get().audio.size()).isEqualTo(3840);
        assertThat(recognition.get().vocabularies).containsExactly(design);
        verify(speech).listen(eq(SpeechToTextProvider.WHISPER), eq(new DictationContext(7L, null, RoundType.CODING)),
                any());
    }

    @Test
    void closingTheSocketDropsTheDictation() throws Exception
    {
        AtomicReference<EchoRecognition> recognition = new AtomicReference<>();
        when(speech.listen(isNull(), any(), any())).thenAnswer(call ->
        {
            recognition.set(new EchoRecognition(call.getArgument(2)));
            return recognition.get();
        });

        WebSocketSession socket = connect("", APP_ORIGIN);
        await().until(() -> types().contains("ready"));
        socket.close();

        await().until(() -> recognition.get().cancelled);
    }

    @Test
    void saysWhyDictationCannotStart() throws Exception
    {
        when(speech.listen(any(), any(), any())).thenThrow(new SpeechException("No Whisper server answers"));

        connect("?provider=WHISPER", APP_ORIGIN);

        await().until(() -> closed.get() != null);
        assertThat(types()).containsExactly("error");
        assertThat(received.getFirst().path("message").asText()).isEqualTo("No Whisper server answers");
    }

    @Test
    void anUnknownProviderMeansTheDefault() throws Exception
    {
        when(speech.listen(isNull(), any(), any())).thenAnswer(call -> new EchoRecognition(call.getArgument(2)));

        connect("?provider=SIRI", APP_ORIGIN);

        await().until(() -> types().contains("ready"));
    }

    @Test
    void reportsEveryProviderTheBrowserCanChoose() throws Exception
    {
        SpeechService.Status status = new SpeechService.Status(
                com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider.AZURE, Availability.READY,
                SpeechToTextProvider.WHISPER, Availability.READY,
                List.of(new SpeechService.DictationProvider(SpeechToTextProvider.AZURE, "Azure", true),
                        new SpeechService.DictationProvider(SpeechToTextProvider.WHISPER, "Whisper", false)));
        when(speech.status(SpeechToTextProvider.WHISPER)).thenReturn(status);
        when(speech.status(null)).thenReturn(status);

        for (String query : List.of("?provider=whisper", "?provider=SIRI", ""))
        {
            HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                            URI.create("http://localhost:" + port + "/api/speech/status" + query)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode body = json.readTree(response.body());
            assertThat(body.path("dictationProviders").findValuesAsText("label")).containsExactly("Azure", "Whisper");
            assertThat(body.path("dictationProviders").get(0).path("livePartials").asBoolean()).isTrue();
        }
        verify(speech).status(SpeechToTextProvider.WHISPER);
        verify(speech, org.mockito.Mockito.times(2)).status(null);
    }

    @Test
    void onlyTheAppsOwnPagesMayListen()
    {
        assertThatThrownBy(() -> connect("", "https://evil.example")).isNotNull();
    }

    @Test
    void streamsSpokenAudioWithItsSampleRate() throws Exception
    {
        byte[] audio = new byte[48_000];
        audio[0] = 7;
        when(speech.speak(eq("Hello."), eq("en-US-AvaNeural"), anyInt())).thenReturn(new ByteArrayInputStream(audio));

        HttpResponse<byte[]> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/api/speech/speak"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"text\":\"Hello.\",\"voice\":\"en-US-AvaNeural\",\"rate\":20}"))
                        .build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue(SpeechController.SAMPLE_RATE_HEADER)).hasValue("24000");
        assertThat(response.body()).isEqualTo(audio);
        verify(speech).speak("Hello.", "en-US-AvaNeural", 20);
    }

    @Test
    void refusesSomethingThatIsNotAVoice() throws Exception
    {
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/api/speech/speak"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"text\":\"Hi\",\"voice\":\"\\\"><break/>\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(400);
    }

    private WebSocketSession connect(String query, String origin) throws Exception
    {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(origin);
        return new StandardWebSocketClient().execute(new AbstractWebSocketHandler()
                {
                    @Override
                    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception
                    {
                        received.add(json.readTree(message.getPayload()));
                    }

                    @Override
                    public void afterConnectionClosed(WebSocketSession session, CloseStatus status)
                    {
                        closed.set(status);
                    }
                }, headers, URI.create("ws://localhost:" + port + DictationSocketHandler.PATH + query))
                .get(Duration.ofSeconds(5).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private List<String> types()
    {
        return received.stream().map(e -> e.path("type").asText()).toList();
    }
}
