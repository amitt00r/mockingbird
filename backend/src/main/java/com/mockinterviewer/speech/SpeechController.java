package com.mockinterviewer.speech;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Speech over HTTP: whether it works, and speaking ({@link SpeechService#speak}). Dictation streams both ways, so it
 * is a WebSocket ({@link DictationSocketHandler}).
 */
@RestController
@RequestMapping("/api/speech")
@RequiredArgsConstructor
public class SpeechController
{

    public static final int MAX_SPEAK_CHARS = 10_000;
    /** The sample rate of {@code /speak}'s audio. */
    public static final String SAMPLE_RATE_HEADER = "X-Sample-Rate";
    public static final int AUDIO_CHUNK_BYTES = 4_800;

    private final SpeechService speech;

    /** @param provider the dictation service chosen in the browser; absent or unknown = the configured default */
    @GetMapping("/status")
    public SpeechService.Status status(@RequestParam(required = false) String provider)
    {
        return speech.status(SpeechService.provider(provider));
    }

    /**
     * @param voice a voice id from {@code interviewer/VoiceCatalog}, such as en-US-AvaNeural
     * @param rate  how much faster (or, below 0, slower) than the voice's normal pace, in percent; null = normal
     */
    public record SpeakRequest(@NotBlank @Size(max = MAX_SPEAK_CHARS) String text,
                               @NotBlank @Pattern(regexp = "[A-Za-z]{2,3}-[A-Za-z0-9]+-[A-Za-z0-9:._-]+") String voice,
                               @Min(-50) @Max(100) Integer rate)
    {
    }

    /** Raw mono 16-bit little-endian samples at the rate in {@value #SAMPLE_RATE_HEADER}, streamed as synthesised. */
    @PostMapping("/speak")
    public ResponseEntity<StreamingResponseBody> speak(@Valid @RequestBody SpeakRequest request)
    {
        InputStream audio = speech.speak(request.text(), request.voice(), request.rate() == null ? 0 : request.rate());
        StreamingResponseBody body = out ->
        {
            try (audio)
            {
                byte[] chunk = new byte[AUDIO_CHUNK_BYTES];
                for (int n = audio.read(chunk); n >= 0; n = audio.read(chunk))
                {
                    out.write(chunk, 0, n);
                    out.flush(); // the browser plays as it arrives
                }
            }
        };
        return ResponseEntity.ok()
                .header(SAMPLE_RATE_HEADER, String.valueOf(TextToSpeech.SAMPLE_RATE))
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }
}
