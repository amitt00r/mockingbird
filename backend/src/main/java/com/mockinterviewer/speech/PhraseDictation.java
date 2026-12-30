package com.mockinterviewer.speech;

import com.mockinterviewer.config.DictationProperties;
import com.mockinterviewer.speech.PhraseRecognition.Transcriber;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import com.mockinterviewer.speech.SpeechToText.Events;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Starts a {@link PhraseRecognition} for a service that transcribes recordings, with what they all share. */
@Component
@RequiredArgsConstructor
public class PhraseDictation
{

    private final DictationProperties props;
    private final VoiceActivityDetector voice;
    private final SpeakerMatcher speakers;
    private final DictationLog dictationLog;

    /** @param profile whose speech to keep; null = anyone's */
    public PhraseRecognition start(Transcriber transcriber, VoiceCheck check, VoiceProfile profile,
            Vocabulary vocabulary, Events events)
    {
        return new PhraseRecognition(transcriber,
                new UtteranceDetector(props.chunkSeconds() * 1000, props.maxChunkSeconds() * 1000), check, voice, speakers,
                profile, vocabulary, dictationLog.start(), events);
    }
}
