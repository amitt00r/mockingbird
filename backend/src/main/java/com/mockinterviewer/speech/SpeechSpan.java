package com.mockinterviewer.speech;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * A stretch of speech in a phrase, in the voice detector's chunks. A stretch counts when it is speech the way
 * Silero's own segmentation finds it (it starts at the threshold and lasts until the probability drops well below it,
 * so scattered noisy chunks never add up to speech), when it is clearly louder than the phrase's own background, and
 * when it isn't far quieter than the candidate has been: they are close to the microphone, while a TV, people across
 * the room or a fan are not. Pure, so it needs no model.
 *
 * @param fromChunk first chunk
 * @param toChunk   chunk after the last one
 */
public record SpeechSpan(int fromChunk, int toChunk)
{

    /** A stretch ends after this many chunks below the lower threshold (about 100 ms). */
    public static final int END_SILENCE_CHUNKS = 3;
    /** The lower threshold, below which speech has stopped, is this far under the threshold (as Silero does). */
    public static final double THRESHOLD_GAP = 0.15;
    /** The background is only judged from at least this many quiet chunks; otherwise loudness isn't checked. */
    public static final int MIN_BACKGROUND_CHUNKS = 4;
    /**
     * Someone close to the microphone in a noisy room: speech this certain (average probability) and this loud (RMS) only
     * has to be {@link #CLOSE_ABOVE_BACKGROUND} times louder than the background, whatever the settings ask.
     */
    public static final double CLOSE_CONFIDENCE = 0.9;
    public static final double CLOSE_LEVEL = 0.05;
    public static final double CLOSE_ABOVE_BACKGROUND = 1.5;

    /**
     * @param threshold        speech probability (0-1) from which speech starts
     * @param minSpeechChunks  a stretch shorter than this is not speech (a cough, a click, a word-like noise)
     * @param aboveBackground  how many times louder (RMS) than the phrase's background a stretch must be
     * @param minLevel         how loud (RMS, 0-1) a stretch must be whatever the background; 0 = any
     */
    public record Settings(double threshold, int minSpeechChunks, double aboveBackground, double minLevel)
    {
    }

    public int chunks()
    {
        return toChunk - fromChunk;
    }

    /**
     * @param probabilities speech probability of each chunk
     * @param levels        loudness (RMS, 0-1) of each chunk
     * @return the stretches of speech, in order; empty when there is none
     */
    public static List<SpeechSpan> find(float[] probabilities, float[] levels, Settings settings)
    {
        double low = Math.max(0.01, settings.threshold() - THRESHOLD_GAP);
        double background = background(probabilities, levels, low);
        return stretches(probabilities, settings.threshold(), low).stream()
                .filter(s -> s.chunks() >= Math.max(1, settings.minSpeechChunks()))
                .filter(s -> loudEnough(s, probabilities, levels, background, settings))
                .toList();
    }

    private static boolean loudEnough(SpeechSpan span, float[] probabilities, float[] levels, double background,
            Settings settings)
    {
        double level = rms(levels, span.fromChunk(), span.toChunk());
        double confidence = IntStream.range(span.fromChunk(), span.toChunk()).mapToDouble(c -> probabilities[c])
                .average().orElse(0);
        double above = confidence >= CLOSE_CONFIDENCE && level >= CLOSE_LEVEL
                ? Math.min(CLOSE_ABOVE_BACKGROUND, settings.aboveBackground()) : settings.aboveBackground();
        return level >= settings.minLevel() && level >= background * above;
    }

    /** Stretches with at most {@code gap} chunks between them joined into one. */
    public static List<SpeechSpan> merged(List<SpeechSpan> spans, int gap)
    {
        List<SpeechSpan> merged = new ArrayList<>();
        for (SpeechSpan span : spans)
        {
            if (!merged.isEmpty() && span.fromChunk() - merged.getLast().toChunk() <= gap)
            {
                merged.add(new SpeechSpan(merged.removeLast().fromChunk(), span.toChunk()));
            }
            else
            {
                merged.add(span);
            }
        }
        return merged;
    }

    /** Stretches with {@code pad} chunks more on each side (within the phrase), joined where they then meet. */
    public static List<SpeechSpan> padded(List<SpeechSpan> spans, int pad, int chunks)
    {
        return merged(spans.stream()
                .map(s -> new SpeechSpan(Math.max(0, s.fromChunk() - pad), Math.min(chunks, s.toChunk() + pad)))
                .toList(), 0);
    }

    static List<SpeechSpan> stretches(float[] probabilities, double threshold, double low)
    {
        List<SpeechSpan> stretches = new ArrayList<>();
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
                stretches.add(new SpeechSpan(start, lastSpeech + 1));
                start = -1;
            }
        }
        if (start >= 0)
        {
            stretches.add(new SpeechSpan(start, lastSpeech + 1));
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

    static double rms(float[] levels, int from, int to)
    {
        double sum = 0;
        for (int i = from; i < to; i++)
        {
            sum += (double) levels[i] * levels[i];
        }
        return Math.sqrt(sum / Math.max(1, to - from));
    }
}
