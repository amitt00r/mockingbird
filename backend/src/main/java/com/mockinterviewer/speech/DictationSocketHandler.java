package com.mockinterviewer.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.speech.SpeechService.DictationContext;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Dictation over one WebSocket at {@value #PATH}, the same for every speech-to-text provider
 * ({@link SpeechService#listen}). Query: {@code provider} (absent or unknown = the default), and what the dictation
 * is for: {@code interviewId}, else {@code candidateId} and {@code roundType}.
 *
 * <ul>
 * <li>browser → server: binary messages of audio ({@link SpeechToText#SAMPLE_RATE}, 16-bit little-endian mono, at
 * most {@value #MAX_AUDIO_MESSAGE_BYTES} bytes each), then the text {@code {"type":"stop"}} to finish; closing the
 * socket instead drops what isn't transcribed yet. {@code {"type":"context","roundType":…}} changes the kind of talk
 * to expect from then on (the dictation test moves between coding and system design sentences)</li>
 * <li>server → browser: JSON {@code {"type":"ready"}} once audio can be sent, {@code partial} (text: the phrase in
 * progress or a status, '' for none), {@code final} (text: a finished phrase), {@code error} (message; the socket then
 * closes) and, after a stop, {@code done} once everything said has been sent (then it closes)</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DictationSocketHandler extends AbstractWebSocketHandler
{

    public static final String PATH = "/api/speech/listen";
    /** Below Tomcat's default message buffer (8 KiB); the browser sends 100 ms (3,200 bytes) at a time. */
    public static final int MAX_AUDIO_MESSAGE_BYTES = 8_192;
    public static final int SEND_TIME_LIMIT_MILLIS = 10_000;
    public static final int SEND_BUFFER_BYTES = 512 * 1024;
    public static final String RECOGNITION = "recognition";
    public static final String SENDER = "sender";
    public static final String CONTEXT = "context";

    private final SpeechService speech;
    private final ObjectMapper json;

    @Override
    public void afterConnectionEstablished(WebSocketSession raw) throws IOException
    {
        WebSocketSession session = new ConcurrentWebSocketSessionDecorator(raw, SEND_TIME_LIMIT_MILLIS,
                SEND_BUFFER_BYTES);
        raw.getAttributes().put(SENDER, session);
        try
        {
            MultiValueMap<String, String> query = UriComponentsBuilder.fromUri(raw.getUri()).build().getQueryParams();
            SpeechToTextProvider provider = SpeechService.provider(query.getFirst("provider"));
            DictationContext context = new DictationContext(param(query, "interviewId", Long::valueOf),
                    param(query, "candidateId", Long::valueOf), param(query, "roundType", RoundType::valueOf));
            raw.getAttributes().put(CONTEXT, context);
            Recognition recognition = speech.listen(provider, context, new SocketEvents(session));
            raw.getAttributes().put(RECOGNITION, recognition);
            send(session, Map.of("type", "ready"));
        }
        catch (IllegalArgumentException e)
        {
            refuse(session, "Dictation could not start: " + e.getMessage());
        }
        catch (SpeechException e)
        {
            log.warn(e.getMessage());
            refuse(session, e.getMessage());
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession raw, BinaryMessage message) throws IOException
    {
        Recognition recognition = (Recognition) raw.getAttributes().get(RECOGNITION);
        if (recognition == null)
        {
            return;
        }
        ByteBuffer payload = message.getPayload();
        if (payload.remaining() % SpeechToText.BYTES_PER_SAMPLE != 0)
        {
            refuse(sender(raw), "Send whole 16-bit audio samples.");
            return;
        }
        byte[] pcm = new byte[payload.remaining()];
        payload.get(pcm);
        recognition.audio(pcm);
    }

    @Override
    protected void handleTextMessage(WebSocketSession raw, TextMessage message) throws IOException
    {
        Recognition recognition = (Recognition) raw.getAttributes().get(RECOGNITION);
        JsonNode command = json.readTree(message.getPayload());
        if (recognition == null)
        {
            return;
        }
        switch (command.path("type").asText())
        {
            case "stop" -> recognition.finish();
            case "context" ->
            {
                DictationContext before = (DictationContext) raw.getAttributes().get(CONTEXT);
                String talk = command.path("roundType").asText("");
                DictationContext after;
                try
                {
                    after = new DictationContext(before.interviewId(), before.candidateId(),
                            talk.isBlank() ? null : RoundType.valueOf(talk));
                }
                catch (IllegalArgumentException e)
                {
                    return; // an unknown kind of talk: keep listening for the current one
                }
                raw.getAttributes().put(CONTEXT, after);
                recognition.vocabulary(speech.vocabulary(after));
            }
            default ->
            {
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession raw, CloseStatus status)
    {
        Recognition recognition = (Recognition) raw.getAttributes().remove(RECOGNITION);
        if (recognition != null)
        {
            recognition.cancel(); // nothing left after "done"; anything still pending after a close is dropped
        }
    }

    @Override
    public void handleTransportError(WebSocketSession raw, Throwable error)
    {
        log.debug("Dictation socket error: {}", error.toString());
    }

    private static <T> T param(MultiValueMap<String, String> query, String name, Function<String, T> parse)
    {
        String value = query.getFirst(name);
        if (value == null || value.isBlank())
        {
            return null;
        }
        try
        {
            return parse.apply(value.strip());
        }
        catch (IllegalArgumentException e)
        {
            throw new IllegalArgumentException("unknown " + name + " '" + value + "'");
        }
    }

    private static WebSocketSession sender(WebSocketSession raw)
    {
        return (WebSocketSession) raw.getAttributes().getOrDefault(SENDER, raw);
    }

    private void refuse(WebSocketSession session, String message)
    {
        send(session, Map.of("type", "error", "message", message));
        close(session);
    }

    private void send(WebSocketSession session, Map<String, ?> event)
    {
        if (!session.isOpen())
        {
            return;
        }
        try
        {
            session.sendMessage(new TextMessage(json.writeValueAsString(event)));
        }
        catch (IOException | IllegalStateException e)
        {
            log.debug("Could not send a dictation event: {}", e.toString());
        }
    }

    private static void close(WebSocketSession session)
    {
        try
        {
            session.close(CloseStatus.NORMAL);
        }
        catch (IOException e)
        {
            log.debug("Could not close a dictation socket: {}", e.toString());
        }
    }

    /** Passes the provider's events on to the browser. */
    @RequiredArgsConstructor
    private final class SocketEvents implements SpeechToText.Events
    {

        private final WebSocketSession session;

        @Override
        public void partial(String text)
        {
            send(session, event("partial", "text", text));
        }

        @Override
        public void phrase(String text)
        {
            send(session, event("final", "text", text));
        }

        @Override
        public void failed(String message)
        {
            refuse(session, message);
        }

        @Override
        public void finished()
        {
            send(session, Map.of("type", "done"));
            close(session);
        }

        private static Map<String, Object> event(String type, String key, String value)
        {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", type);
            event.put(key, value == null ? "" : value);
            return event;
        }
    }
}
