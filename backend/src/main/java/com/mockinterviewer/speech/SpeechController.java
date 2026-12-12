package com.mockinterviewer.speech;

import com.mockinterviewer.common.BadRequestException;
import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.interview.RoundType;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/speech")
@RequiredArgsConstructor
@Slf4j
public class SpeechController
{

    /** Longest phrase accepted; the browser cuts them shorter than Whisper's 30-second window. */
    public static final int MAX_PHRASE_SECONDS = 60;
    public static final int MAX_PHRASE_BYTES =
            MAX_PHRASE_SECONDS * WhisperClient.SAMPLE_RATE * WhisperClient.BYTES_PER_SAMPLE;

    private final SpeechTokenService tokens;
    private final SpeechProperties props;
    private final WhisperClient whisper;
    private final VoiceActivityDetector voice;
    private final DictationVocabulary vocabulary;

    /**
     * @param enabled false when speech isn't configured or Azure rejected the key; the UI then runs text-only
     * @param reason  why speech is unavailable, for display
     * @param expiresInSeconds how long the token stays valid; the browser must not reuse it past that
     */
    public record SpeechToken(boolean enabled, String token, String region, String reason, Long expiresInSeconds)
    {
    }

    @GetMapping("/token")
    public SpeechToken token()
    {
        if (!tokens.enabled())
        {
            return new SpeechToken(false, null, null,
                    "Voice is off: set AZURE_SPEECH_KEY and AZURE_SPEECH_REGION for the backend.", null);
        }
        try
        {
            SpeechTokenService.IssuedToken issued = tokens.issue();
            return new SpeechToken(true, issued.token(), tokens.region(), null, issued.expiresInSeconds());
        }
        catch (RestClientException e)
        {
            log.warn("Azure Speech token request failed", e);
            return new SpeechToken(false, null, null,
                    "Voice is unavailable: Azure Speech rejected the token request. Check the key and region.", null);
        }
    }

    /**
     * @param provider  what transcribes the microphone: AZURE (the browser connects with a token) or WHISPER (the
     *                  browser posts each phrase to {@code /transcribe})
     * @param available whether it can be used now; for AZURE only whether it is configured
     * @param reason    why it is unavailable, for display
     */
    public record SpeechToText(SpeechToTextProvider provider, boolean available, String reason)
    {
    }

    /** @param provider the one chosen in the browser; absent = the configured default */
    @GetMapping("/speech-to-text")
    public SpeechToText speechToText(@RequestParam(required = false) SpeechToTextProvider provider)
    {
        return switch (provider == null ? props.speechToTextProvider() : provider)
        {
            case AZURE -> new SpeechToText(SpeechToTextProvider.AZURE, tokens.enabled(), tokens.enabled() ? null
                    : "Dictation is off: set AZURE_SPEECH_KEY and AZURE_SPEECH_REGION for the backend.");
            case WHISPER ->
            {
                if (!props.whisper().configured())
                {
                    yield new SpeechToText(SpeechToTextProvider.WHISPER, false,
                            "Whisper is not set up: set WHISPER_URL for the backend, such as tcp://localhost:10300.");
                }
                boolean reachable = whisper.reachable();
                yield new SpeechToText(SpeechToTextProvider.WHISPER, reachable, reachable ? null
                        : "Dictation is unavailable: no Whisper server answers at " + whisper.url() + ".");
            }
        };
    }

    /**
     * @param text        what was said; empty when nothing was
     * @param heardSpeech false when the voice detector found no speech, so Whisper wasn't asked
     */
    public record Transcript(String text, boolean heardSpeech)
    {
    }

    /**
     * Transcribes one phrase with Whisper: 16 kHz mono signed 16-bit little-endian samples, without a header.
     *
     * @param interviewId the interview being answered, so Whisper is told its question and the candidate's terms
     * @param candidateId the candidate dictating outside an interview (Nikolai's chat), for their resume's terms
     * @param roundType   outside an interview, the kind of talk to expect: CODING or SYSTEM_DESIGN adds that kind of
     *                    interview's words
     */
    @PostMapping(path = "/transcribe", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public Transcript transcribe(@RequestBody byte[] pcm, @RequestParam(required = false) Long interviewId,
            @RequestParam(required = false) Long candidateId, @RequestParam(required = false) RoundType roundType)
    {
        if (!props.whisper().configured())
        {
            throw new BadRequestException("Whisper is not set up: set WHISPER_URL for the backend.");
        }
        if (pcm.length % WhisperClient.BYTES_PER_SAMPLE != 0 || pcm.length > MAX_PHRASE_BYTES)
        {
            throw new BadRequestException(
                    "Send 16-bit audio samples, at most " + MAX_PHRASE_SECONDS + " seconds of them.");
        }
        if (props.whisper().voiceDetection())
        {
            Optional<byte[]> speech = voice.speechIn(pcm, props.whisper().voiceThreshold(),
                    props.whisper().voiceAboveBackground());
            if (speech.isEmpty())
            {
                log.debug("No speech in {} ms of audio; not sent to Whisper",
                        pcm.length * 1000L / (WhisperClient.SAMPLE_RATE * WhisperClient.BYTES_PER_SAMPLE));
                return new Transcript("", false);
            }
            pcm = speech.get();
        }
        return new Transcript(whisper.transcribe(pcm, vocabulary.promptFor(interviewId, candidateId, roundType)), true);
    }
}
