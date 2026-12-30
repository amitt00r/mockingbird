package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.speech.SpeechToText.Events;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Everything the app does with speech, whichever services do it. The two directions are independent, each behind its
 * own interface with its own provider setting, so any combination works: {@link #listen} turns the candidate's speech
 * into text ({@link SpeechToText}: Azure or Whisper, as chosen in the browser, else
 * {@code app.speech.speech-to-text-provider}) and {@link #speak} turns the interviewers' and Nikolai's text into
 * speech ({@link TextToSpeech}: {@code app.speech.text-to-speech-provider}, Azure so far). The browser only records and
 * plays audio: both go through the backend, so keys stay here and every provider works the same.
 */
@Service
@RequiredArgsConstructor
public class SpeechService
{

    private final SpeechProperties props;
    private final List<SpeechToText> recognizers;
    private final List<TextToSpeech> voices;
    private final DictationVocabulary vocabulary;
    private final VoiceEnrolment enrolment;

    /**
     * @param voicesProvider    what {@link #speak} uses
     * @param voices            whether {@link #speak} works
     * @param dictationProvider  what {@link #listen} uses for the browser's choice
     * @param dictation          whether {@link #listen} works
     * @param dictationProviders every speech-to-text provider the browser can choose, so the UI lists them without
     *                           knowing them in advance
     */
    public record Status(TextToSpeechProvider voicesProvider, Availability voices,
                         SpeechToTextProvider dictationProvider, Availability dictation,
                         List<DictationProvider> dictationProviders)
    {
    }

    /**
     * @param livePartials whether its partial text is the phrase in progress rather than a status
     */
    public record DictationProvider(SpeechToTextProvider provider, String label, boolean livePartials)
    {
    }

    /** The provider named by the browser, case ignored; null (the default) when it names none this server knows. */
    public static SpeechToTextProvider provider(String name)
    {
        if (name == null || name.isBlank())
        {
            return null;
        }
        try
        {
            return SpeechToTextProvider.valueOf(name.strip().toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException e)
        {
            return null; // a choice saved in the browser for a provider this server no longer has
        }
    }

    /**
     * What a dictation is for, so the speech-to-text service is told the words likely to come up
     * ({@link DictationVocabulary}).
     *
     * @param interviewId the interview being answered
     * @param candidateId the candidate dictating outside an interview (Nikolai's chat)
     * @param roundType   outside an interview, the kind of talk to expect (CODING, SYSTEM_DESIGN)
     */
    public record DictationContext(Long interviewId, Long candidateId, RoundType roundType)
    {
    }

    /** @param provider the browser's choice; null = the configured default */
    public Status status(SpeechToTextProvider provider)
    {
        TextToSpeech voice = voice();
        SpeechToText recognizer = recognizer(provider);
        List<DictationProvider> providers = recognizers.stream()
                .sorted(Comparator.comparing(SpeechToText::provider))
                .map(r -> new DictationProvider(r.provider(), r.label(), r.livePartials()))
                .toList();
        return new Status(voice.provider(), voice.availability(), recognizer.provider(), recognizer.availability(),
                providers);
    }

    /**
     * Starts transcribing streamed audio ({@link SpeechToText#SAMPLE_RATE}); returns once audio can be sent.
     *
     * @param provider the browser's choice; null = the configured default
     * @throws SpeechException when the provider is unavailable or refuses to start
     */
    public Recognition listen(SpeechToTextProvider provider, DictationContext context, Events events)
    {
        SpeechToText recognizer = recognizer(provider);
        Availability availability = recognizer.availability();
        if (!availability.enabled())
        {
            throw new SpeechException(availability.reason());
        }
        return recognizer.start(vocabulary(context),
                enrolment.profileFor(context.interviewId(), context.candidateId()), events);
    }

    /** The words likely to come up in a dictation for {@code context}. */
    public Vocabulary vocabulary(DictationContext context)
    {
        return vocabulary.vocabularyFor(context.interviewId(), context.candidateId(), context.roundType());
    }

    /**
     * Speaks {@code text}; the audio ({@link TextToSpeech#SAMPLE_RATE}) streams as it is synthesised.
     *
     * @throws SpeechException when voices are unavailable or the service refuses
     */
    public InputStream speak(String text, String voice, int ratePercent)
    {
        TextToSpeech speaker = voice();
        Availability availability = speaker.availability();
        if (!availability.enabled())
        {
            throw new SpeechException(availability.reason());
        }
        return speaker.speak(text, voice, ratePercent);
    }

    private TextToSpeech voice()
    {
        TextToSpeechProvider wanted = props.textToSpeechProvider();
        return voices.stream()
                .filter(v -> v.provider() == wanted)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No text-to-speech provider " + wanted));
    }

    private SpeechToText recognizer(SpeechToTextProvider provider)
    {
        SpeechToTextProvider wanted = provider == null ? props.speechToTextProvider() : provider;
        return recognizers.stream()
                .filter(r -> r.provider() == wanted)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No speech-to-text provider " + wanted));
    }
}
