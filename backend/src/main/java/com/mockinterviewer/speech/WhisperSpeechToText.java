package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.speech.PhraseRecognition.Transcriber;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Dictation through a Whisper server ({@link WhisperClient}, the Wyoming protocol), phrase by phrase
 * ({@link PhraseRecognition}). Each phrase carries the dictation's {@link Vocabulary} as Whisper's prompt.
 */
@Component
@RequiredArgsConstructor
public class WhisperSpeechToText implements SpeechToText
{

    private final SpeechProperties props;
    private final WhisperClient whisper;
    private final PhraseDictation dictation;

    @Override
    public SpeechToTextProvider provider()
    {
        return SpeechToTextProvider.WHISPER;
    }

    @Override
    public String label()
    {
        return "Whisper";
    }

    @Override
    public boolean livePartials()
    {
        return false;
    }

    @Override
    public Availability availability()
    {
        if (!props.whisper().configured())
        {
            return Availability.off(
                    "Whisper is not set up: set WHISPER_URL for the backend, such as tcp://localhost:10300.");
        }
        return whisper.reachable() ? Availability.READY
                : Availability.off("Dictation is unavailable: no Whisper server answers at " + whisper.url() + ".");
    }

    @Override
    public Recognition start(Vocabulary vocabulary, VoiceProfile profile, Events events)
    {
        SpeechProperties.Whisper settings = props.whisper();
        if (!settings.configured())
        {
            throw new SpeechException("Whisper is not set up: set WHISPER_URL for the backend.");
        }
        return dictation.start(new WhisperTranscriber(whisper),
                new VoiceCheck(settings.voiceDetection(), settings.voiceThreshold(), settings.voiceAboveBackground()),
                profile, vocabulary, events);
    }

    private record WhisperTranscriber(WhisperClient whisper) implements Transcriber
    {
        @Override
        public String transcribe(byte[] pcm, Vocabulary vocabulary)
        {
            return whisper.transcribe(pcm, prompt(vocabulary));
        }

        @Override
        public String prompt(Vocabulary vocabulary)
        {
            return vocabulary.whisperPrompt();
        }
    }
}
