package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import java.io.InputStream;

/**
 * A service that speaks text in a chosen voice: the interviewers' and Nikolai's voices. Independent of
 * {@link SpeechToText}: which one speaks is {@code app.speech.text-to-speech-provider}, whatever transcribes.
 */
public interface TextToSpeech
{

    /** What {@link #speak} returns: mono, signed 16-bit little-endian samples at this rate. */
    int SAMPLE_RATE = 24_000;

    TextToSpeechProvider provider();

    Availability availability();

    /**
     * @param voice       a voice id from {@code interviewer/VoiceCatalog}
     * @param ratePercent how much faster (or, below 0, slower) than the voice's normal pace
     * @return the audio, streamed as it is synthesised; closing it stops the synthesis
     * @throws SpeechException when the service refuses
     */
    InputStream speak(String text, String voice, int ratePercent);
}
