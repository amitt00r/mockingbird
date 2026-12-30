package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;

/**
 * A service that turns the candidate's speech into text as it streams in. Every provider takes the same audio and
 * reports through the same {@link Events}, so the browser can't tell them apart: it streams the microphone to
 * {@code /api/speech/listen} ({@link DictationSocketHandler}) and gets partial and finished phrases back. Independent
 * of {@link TextToSpeech}: any dictation provider works with any voice provider.
 */
public interface SpeechToText
{

    /** What the browser sends: mono, signed 16-bit little-endian samples at this rate. */
    int SAMPLE_RATE = 16_000;
    int BYTES_PER_SAMPLE = 2;

    SpeechToTextProvider provider();

    /** Its name in the UI, which lists the providers from {@code /api/speech/status}. */
    String label();

    /**
     * Whether its partial text is the phrase in progress (shown as it is spoken), rather than a status such as
     * "Hearing you".
     */
    boolean livePartials();

    Availability availability();

    /**
     * Starts transcribing; returns once audio can be sent. Events may come on any thread, one at a time.
     *
     * @param vocabulary names and terms likely to come up, so they are recognised
     * @param profile    the enrolled voice to listen to, ignoring others; null hears everyone. Services that
     *                   transcribe the stream themselves (Azure) can't use it and hear everyone
     * @throws SpeechException when the service refuses to start
     */
    Recognition start(Vocabulary vocabulary, VoiceProfile profile, Events events);

    /** Hears everyone. */
    default Recognition start(Vocabulary vocabulary, Events events)
    {
        return start(vocabulary, null, events);
    }

    /** One dictation, from the microphone opening to it closing. */
    interface Recognition
    {

        /** More audio, in the order it was recorded; any length of whole samples. */
        void audio(byte[] pcm);

        /** What the rest of the dictation is about changed: the words to listen for from now on. */
        void vocabulary(Vocabulary vocabulary);

        /** No more audio: transcribes what is left, then calls {@link Events#finished()}. */
        void finish();

        /** Drops whatever isn't transcribed yet; no events follow. */
        void cancel();
    }

    interface Events
    {

        /**
         * The phrase in progress, or what is happening to it when the provider has no live transcript ("Hearing
         * you", "Transcribing"); '' when there is none. Repeated while speech goes on, so it can reset a silence clock.
         */
        void partial(String text);

        /** A finished phrase. */
        void phrase(String text);

        /** Dictation stopped working; no events follow. */
        void failed(String message);

        /** Everything said after {@link Recognition#finish()} has been delivered. */
        void finished();
    }
}
