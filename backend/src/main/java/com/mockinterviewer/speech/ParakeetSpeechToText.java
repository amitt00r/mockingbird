package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Dictation through an NVIDIA Parakeet server in its own container ({@link ParakeetClient}), phrase by phrase
 * ({@link PhraseRecognition}), like Whisper. Parakeet writes punctuation and casing itself; its HTTP API takes no
 * prompt, so the dictation's {@link Vocabulary} isn't sent.
 */
@Component
@RequiredArgsConstructor
public class ParakeetSpeechToText implements SpeechToText
{

    private final SpeechProperties props;
    private final ParakeetClient parakeet;
    private final PhraseDictation dictation;

    @Override
    public SpeechToTextProvider provider()
    {
        return SpeechToTextProvider.PARAKEET;
    }

    @Override
    public String label()
    {
        return "NVIDIA Parakeet";
    }

    @Override
    public boolean livePartials()
    {
        return false;
    }

    @Override
    public Availability availability()
    {
        if (!props.parakeet().configured())
        {
            return Availability.off(
                    "Parakeet is not set up: set PARAKEET_URL for the backend, such as http://localhost:5092.");
        }
        String problem = parakeet.problem();
        return problem == null ? Availability.READY : Availability.off("Dictation is unavailable: " + problem + ".");
    }

    @Override
    public Recognition start(Vocabulary vocabulary, VoiceProfile profile, Events events)
    {
        SpeechProperties.Parakeet settings = props.parakeet();
        if (!settings.configured())
        {
            throw new SpeechException("Parakeet is not set up: set PARAKEET_URL for the backend.");
        }
        return dictation.start((pcm, words) -> parakeet.transcribe(pcm),
                new VoiceCheck(settings.voiceDetection(), settings.voiceThreshold(), settings.voiceAboveBackground()),
                profile, vocabulary, events);
    }
}
