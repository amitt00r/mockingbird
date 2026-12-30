package com.mockinterviewer.speech;

/**
 * Audio cut from the microphone's stream ({@link UtteranceDetector}), to be transcribed on its own.
 *
 * @param samples     -1 to 1, at {@link SpeechToText#SAMPLE_RATE}
 * @param startMillis where it starts in the dictation
 * @param sound       false when it is only the quiet end of a phrase, kept so that the phrase is known to be over
 * @param repeats     it starts with the end of the chunk before, which was cut mid-speech
 * @param end         why it ends where it does
 */
public record SpeechChunk(float[] samples, long startMillis, boolean sound, boolean repeats, End end)
{

    public enum End
    {
        /** Nobody spoke for a while, or the microphone closed: the phrase is over. */
        SILENCE,
        /** A short pause between words; the phrase goes on in the next chunk. */
        SHORT_PAUSE,
        /** No pause came in time; the next chunk repeats this one's last second. */
        MID_SPEECH
    }

    public long millis()
    {
        return samples.length * 1000L / SpeechToText.SAMPLE_RATE;
    }
}
