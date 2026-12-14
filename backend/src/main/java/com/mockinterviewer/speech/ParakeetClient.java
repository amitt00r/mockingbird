package com.mockinterviewer.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.SpeechProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Transcribes phrases with an NVIDIA Parakeet server running in its own container, over the OpenAI-style HTTP API
 * that NVIDIA's Speech NIM containers and the community CPU builds share: {@code POST /v1/audio/transcriptions},
 * multipart with the audio as a 16 kHz WAV {@code file} (lossless), plus {@code language} and {@code model} when set;
 * the reply is {@code {"text": ...}}. No model runs in the backend.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ParakeetClient
{

    public static final String TRANSCRIBE_PATH = "/v1/audio/transcriptions";
    /** NIM's readiness check (503 while the model loads); community servers answer {@link #HEALTH_PATH}. */
    public static final String READY_PATH = "/v1/health/ready";
    public static final String HEALTH_PATH = "/health";
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration CHECK_TIMEOUT = Duration.ofSeconds(3);
    public static final int MAX_ERROR_CHARS = 300;

    private final SpeechProperties props;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    public URI url()
    {
        return props.parakeet().url();
    }

    /** Whether the server is up and its model loaded; null when it is, else why not. */
    public String problem()
    {
        try
        {
            int ready = get(READY_PATH);
            if (ready == 404)
            {
                ready = get(HEALTH_PATH);
            }
            if (ready / 100 == 2)
            {
                return null;
            }
            return ready == 503 ? "the Parakeet server at " + url() + " is still loading its model"
                    : "the Parakeet server at " + url() + " is not ready (HTTP " + ready + ")";
        }
        catch (IOException e)
        {
            log.warn("Parakeet server at {} is not reachable: {}", url(), e.toString());
            return "no Parakeet server answers at " + url();
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            return "the check was interrupted";
        }
    }

    /**
     * @param pcm 16 kHz mono signed 16-bit little-endian samples
     * @return what was said; empty when nothing was
     */
    public String transcribe(byte[] pcm)
    {
        SpeechProperties.Parakeet settings = props.parakeet();
        String boundary = "----parakeet" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream(pcm.length + 1024);
        if (settings.language() != null && !settings.language().isBlank())
        {
            field(body, boundary, "language", settings.language().strip());
        }
        if (settings.model() != null && !settings.model().isBlank())
        {
            field(body, boundary, "model", settings.model().strip());
        }
        field(body, boundary, "response_format", "json");
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"phrase.wav\""
                + "\r\nContent-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(wav(pcm));
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder request = HttpRequest.newBuilder(url().resolve(TRANSCRIBE_PATH))
                .timeout(Duration.ofSeconds(settings.timeoutSeconds()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (settings.apiKey() != null && !settings.apiKey().isBlank())
        {
            request.header("Authorization", "Bearer " + settings.apiKey().strip());
        }
        long started = System.nanoTime();
        try
        {
            HttpResponse<String> response = http.send(request.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2)
            {
                throw new SpeechException("The Parakeet server at " + url() + " did not transcribe the audio (HTTP "
                        + response.statusCode() + errorDetail(response.body()) + ").");
            }
            String text = json.readTree(response.body()).path("text").asText("").strip();
            log.debug("Parakeet transcribed {} ms of audio in {} ms",
                    pcm.length * 1000L / (SpeechToText.SAMPLE_RATE * SpeechToText.BYTES_PER_SAMPLE),
                    (System.nanoTime() - started) / 1_000_000);
            return text;
        }
        catch (IOException e)
        {
            throw new SpeechException("The Parakeet server at " + url() + " did not transcribe the audio: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SpeechException("Transcription was interrupted.", e);
        }
    }

    /** A WAV file of the samples: 16 kHz, mono, 16-bit PCM. */
    static byte[] wav(byte[] pcm)
    {
        int rate = SpeechToText.SAMPLE_RATE;
        int bytesPerSample = SpeechToText.BYTES_PER_SAMPLE;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcm.length)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII))
                .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * bytesPerSample).putShort((short) bytesPerSample)
                .putShort((short) (8 * bytesPerSample))
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length);
        byte[] wav = new byte[44 + pcm.length];
        System.arraycopy(header.array(), 0, wav, 0, 44);
        System.arraycopy(pcm, 0, wav, 44, pcm.length);
        return wav;
    }

    private int get(String path) throws IOException, InterruptedException
    {
        HttpRequest.Builder request = HttpRequest.newBuilder(url().resolve(path)).timeout(CHECK_TIMEOUT).GET();
        String key = props.parakeet().apiKey();
        if (key != null && !key.isBlank())
        {
            request.header("Authorization", "Bearer " + key.strip());
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static void field(ByteArrayOutputStream body, String boundary, String name, String value)
    {
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value
                + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    /** NIM replies {"detail": ...}, OpenAI-style servers {"error": {"message": ...}}. */
    private String errorDetail(String body)
    {
        String detail;
        try
        {
            JsonNode reply = json.readTree(body);
            detail = reply.path("detail").asText(reply.path("error").path("message").asText(""));
        }
        catch (IOException | RuntimeException e)
        {
            detail = body == null ? "" : body.strip();
        }
        if (detail.length() > MAX_ERROR_CHARS)
        {
            detail = detail.substring(0, MAX_ERROR_CHARS) + "…";
        }
        return detail.isEmpty() ? "" : ": " + detail;
    }
}
