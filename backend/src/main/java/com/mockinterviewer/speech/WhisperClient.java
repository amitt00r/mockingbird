package com.mockinterviewer.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Transcribes audio with a Whisper server over the Wyoming protocol (wyoming-mlx-whisper, wyoming-faster-whisper, ...).
 * Each event is one line of JSON, followed by {@code data_length} bytes of JSON and {@code payload_length} bytes of
 * audio. One connection per phrase, since servers close it after the transcript.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WhisperClient
{

    public static final int SAMPLE_RATE = 16_000;
    public static final int BYTES_PER_SAMPLE = 2;
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final int CHUNK_BYTES = 32_000;
    /** Longest header line or JSON block accepted, so a server that isn't Wyoming can't fill the memory. */
    public static final int MAX_EVENT_BYTES = 1_000_000;

    private final SpeechProperties props;
    private final ObjectMapper json;

    private record Event(String type, JsonNode data)
    {
    }

    /** Whether something accepts connections at the configured address. */
    public boolean reachable()
    {
        try (Socket socket = connect())
        {
            return true;
        }
        catch (IOException e)
        {
            log.warn("Whisper server at {} is not reachable: {}", url(), e.toString());
            return false;
        }
    }

    public URI url()
    {
        return props.whisper().url();
    }

    /**
     * @param pcm    16 kHz mono signed 16-bit little-endian samples
     * @param prompt Whisper's initial prompt ({@link WhisperPrompt}): text it reads as coming just before, so names in
     *               it are recognised; blank for none. Sent as the Wyoming {@code context.initial_prompt}, which
     *               wyoming-mlx-whisper uses per request; servers that don't read it ignore it
     * @return what was said; empty when Whisper heard nothing
     */
    public String transcribe(byte[] pcm, String prompt)
    {
        long started = System.nanoTime();
        try (Socket socket = connect())
        {
            socket.setSoTimeout(Math.toIntExact(Duration.ofSeconds(props.whisper().timeoutSeconds()).toMillis()));
            send(new BufferedOutputStream(socket.getOutputStream()), pcm, prompt);
            String text = readTranscript(new BufferedInputStream(socket.getInputStream()));
            log.debug("Whisper transcribed {} ms of audio in {} ms",
                    pcm.length * 1000L / (SAMPLE_RATE * BYTES_PER_SAMPLE), (System.nanoTime() - started) / 1_000_000);
            return text;
        }
        catch (IOException e)
        {
            throw new WhisperException("The Whisper server at " + url() + " did not transcribe the audio: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
    }

    private Socket connect() throws IOException
    {
        Socket socket = new Socket();
        try
        {
            socket.connect(new InetSocketAddress(url().getHost(), url().getPort()),
                    Math.toIntExact(CONNECT_TIMEOUT.toMillis()));
            return socket;
        }
        catch (IOException e)
        {
            socket.close();
            throw e;
        }
    }

    private void send(OutputStream out, byte[] pcm, String prompt) throws IOException
    {
        String language = props.whisper().language();
        Map<String, Object> format = Map.of("rate", SAMPLE_RATE, "width", BYTES_PER_SAMPLE, "channels", 1);
        Map<String, Object> transcribe = new LinkedHashMap<>();
        if (language != null && !language.isBlank())
        {
            transcribe.put("language", language);
        }
        if (prompt != null && !prompt.isBlank())
        {
            transcribe.put("context", Map.of("initial_prompt", prompt));
        }
        write(out, "transcribe", transcribe, new byte[0]);
        write(out, "audio-start", format, new byte[0]);
        for (int from = 0; from < pcm.length; from += CHUNK_BYTES)
        {
            write(out, "audio-chunk", format, Arrays.copyOfRange(pcm, from, Math.min(pcm.length, from + CHUNK_BYTES)));
        }
        write(out, "audio-stop", Map.of(), new byte[0]);
        out.flush();
    }

    private void write(OutputStream out, String type, Map<String, Object> data, byte[] payload) throws IOException
    {
        byte[] dataBytes = data.isEmpty() ? new byte[0] : json.writeValueAsBytes(data);
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("type", type);
        if (dataBytes.length > 0)
        {
            header.put("data_length", dataBytes.length);
        }
        if (payload.length > 0)
        {
            header.put("payload_length", payload.length);
        }
        out.write(json.writeValueAsBytes(header));
        out.write('\n');
        out.write(dataBytes);
        out.write(payload);
    }

    /** Skips anything else the server sends first, such as a streaming server's partial transcripts. */
    private String readTranscript(InputStream in) throws IOException
    {
        while (true)
        {
            Event event = read(in);
            if ("transcript".equals(event.type()))
            {
                return event.data().path("text").asText("").strip();
            }
            if ("error".equals(event.type()))
            {
                throw new IOException(event.data().path("text").asText("unknown error"));
            }
        }
    }

    private Event read(InputStream in) throws IOException
    {
        JsonNode header = json.readTree(readLine(in));
        int dataLength = header.path("data_length").asInt(0);
        JsonNode data = dataLength > 0 ? json.readTree(readBytes(in, dataLength)) : header.path("data");
        int payloadLength = header.path("payload_length").asInt(0);
        if (payloadLength > 0)
        {
            in.skipNBytes(payloadLength);
        }
        return new Event(header.path("type").asText(), data);
    }

    private static String readLine(InputStream in) throws IOException
    {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != '\n')
        {
            if (b < 0)
            {
                throw new EOFException("it closed the connection without a transcript");
            }
            if (line.size() >= MAX_EVENT_BYTES)
            {
                throw new IOException("it does not speak the Wyoming protocol");
            }
            line.write(b);
        }
        return line.toString(StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(InputStream in, int length) throws IOException
    {
        if (length > MAX_EVENT_BYTES)
        {
            throw new IOException("its reply is too large");
        }
        byte[] bytes = in.readNBytes(length);
        if (bytes.length < length)
        {
            throw new EOFException("it closed the connection without a transcript");
        }
        return bytes;
    }
}
