package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Speaks with Azure AI Speech's REST API: SSML in, raw PCM out ({@link TextToSpeech#SAMPLE_RATE}), streamed as Azure
 * synthesises it, so playback starts before the whole text is spoken.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AzureTextToSpeech implements TextToSpeech
{

    public static final String OUTPUT_FORMAT = "raw-24khz-16bit-mono-pcm";
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** Until the audio starts; the stream itself can take longer. */
    public static final Duration RESPONSE_TIMEOUT = Duration.ofSeconds(30);
    public static final int MAX_ERROR_CHARS = 300;

    private final AzureSpeechAccount account;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    @Override
    public TextToSpeechProvider provider()
    {
        return TextToSpeechProvider.AZURE;
    }

    @Override
    public Availability availability()
    {
        return account.availability("Voice");
    }

    @Override
    public InputStream speak(String text, String voice, int ratePercent)
    {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://" + account.region() + ".tts.speech.microsoft.com/cognitiveservices/v1"))
                .timeout(RESPONSE_TIMEOUT)
                .header("Ocp-Apim-Subscription-Key", account.key())
                .header("Content-Type", "application/ssml+xml")
                .header("X-Microsoft-OutputFormat", OUTPUT_FORMAT)
                .header("User-Agent", "mock-interviewer")
                .POST(HttpRequest.BodyPublishers.ofString(ssml(text, voice, ratePercent), StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response;
        try
        {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        }
        catch (IOException e)
        {
            throw new SpeechException("Azure Speech could not be reached: " + e.getMessage(), e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SpeechException("Speaking was interrupted.", e);
        }
        if (response.statusCode() != 200)
        {
            String detail;
            try (InputStream body = response.body())
            {
                byte[] bytes = body.readNBytes(MAX_ERROR_CHARS);
                detail = new String(bytes, StandardCharsets.UTF_8).strip();
            }
            catch (IOException e)
            {
                detail = "";
            }
            throw new SpeechException("Azure Speech could not speak in voice " + voice + " (HTTP "
                    + response.statusCode() + (detail.isEmpty() ? "" : ": " + detail) + ").");
        }
        return response.body();
    }

    /** The SSML for {@code text}: the voice's own language and the given pace. */
    static String ssml(String text, String voice, int ratePercent)
    {
        String[] parts = voice.split("-");
        String language = parts.length >= 2 ? parts[0] + "-" + parts[1] : "en-US";
        String rate = (ratePercent > 0 ? "+" : "") + ratePercent + "%";
        return "<speak version=\"1.0\" xmlns=\"http://www.w3.org/2001/10/synthesis\" xml:lang=\"" + escape(language)
                + "\"><voice name=\"" + escape(voice) + "\"><prosody rate=\"" + rate + "\">" + escape(text)
                + "</prosody></voice></speak>";
    }

    private static String escape(String s)
    {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
