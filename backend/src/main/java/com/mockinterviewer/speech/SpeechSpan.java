package com.mockinterviewer.speech;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where the speech is in a phrase, in the voice detector's chunks, from a little before the first stretch of speech to
 * a little after the last. A stretch counts when it is speech the way Silero's own segmentation finds it (it starts at
 * the threshold and lasts until the probability drops well below it, so scattered noisy chunks never add up to
 * speech) and when it is clearly louder than the phrase's own background: the candidate is close to the microphone,
 * while a TV, people across the room or a fan are not. Pure, so it needs no model.
 *
 * @param fromChunk    first chunk to keep
 * @param toChunk      chunk after the last one to keep
 * @param speechChunks chunks in the stretches kept
 */
public record SpeechSpan(int fromChunk, int toChunk, int speechChunks)
{

    /** A stretch ends after this many chunks below the lower threshold (about 100 ms). */
    public static final int END_SILENCE_CHUNKS = 3;
    /** The lower threshold, below which speech has stopped, is this far under the threshold (as Silero does). */
    public static final double THRESHOLD_GAP = 0.15;
    /** The background is only judged from at least this many quiet chunks; otherwise loudness isn't checked. */
    public static final int MIN_BACKGROUND_CHUNKS = 4;

    /**
     * @param threshold        speech probability (0-1) from which speech starts
     * @param minSpeechChunks  a stretch shorter than this is not speech (a cough, a click, a word-like noise)
     * @param padChunks        kept on each side, so the first and last sounds aren't cut off
     * @param aboveBackground  how many times louder (RMS) than the phrase's background a stretch must be
     */
    public record Settings(double threshold, int minSpeechChunks, int padChunks, double aboveBackground)
    {
    }

    /**
     * @param probabilities speech probability of each chunk
     * @param levels        loudness (RMS, 0-1) of each chunk
     * @return null when there is no speech
     */
    public static SpeechSpan find(float[] probabilities, float[] levels, Settings settings)
    {
        double low = Math.max(0.01, settings.threshold() - THRESHOLD_GAP);
        double background = background(probabilities, levels, low);
        int first = -1;
        int last = -1;
        int speech = 0;
        for (int[] stretch : stretches(probabilities, settings.threshold(), low))
        {
            int length = stretch[1] - stretch[0];
            if (length < Math.max(1, settings.minSpeechChunks())
                    || (background > 0 && rms(levels, stretch[0], stretch[1]) < background * settings.aboveBackground()))
            {
                continue;
            }
            first = first < 0 ? stretch[0] : first;
            last = stretch[1];
            speech += length;
        }
        if (speech == 0)
        {
            return null;
        }
        return new SpeechSpan(Math.max(0, first - settings.padChunks()),
                Math.min(probabilities.length, last + settings.padChunks()), speech);
    }

    /** Stretches of speech as [start, end) chunk ranges. */
    static List<int[]> stretches(float[] probabilities, double threshold, double low)
    {
        List<int[]> stretches = new ArrayList<>();
        int start = -1;
        int lastSpeech = -1;
        for (int i = 0; i < probabilities.length; i++)
        {
            if (probabilities[i] >= threshold)
            {
                start = start < 0 ? i : start;
                lastSpeech = i;
            }
            else if (start >= 0 && probabilities[i] < low && i - lastSpeech >= END_SILENCE_CHUNKS)
            {
                stretches.add(new int[] {start, lastSpeech + 1});
                start = -1;
            }
        }
        if (start >= 0)
        {
            stretches.add(new int[] {start, lastSpeech + 1});
        }
        return stretches;
    }

    /** The median loudness of the chunks that aren't speech; 0 when there are too few to tell. */
    static double background(float[] probabilities, float[] levels, double low)
    {
        float[] quiet = new float[probabilities.length];
        int count = 0;
        for (int i = 0; i < probabilities.length; i++)
        {
            if (probabilities[i] < low)
            {
                quiet[count++] = levels[i];
            }
        }
        if (count < MIN_BACKGROUND_CHUNKS)
        {
            return 0;
        }
        float[] sorted = Arrays.copyOf(quiet, count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }

    private static double rms(float[] levels, int from, int to)
    {
        double sum = 0;
        for (int i = from; i < to; i++)
        {
            sum += (double) levels[i] * levels[i];
        }
        return Math.sqrt(sum / (to - from));
    }
}
