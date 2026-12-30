package com.mockinterviewer.speech;

import com.mockinterviewer.speech.SpeechChunk.End;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits streamed microphone audio into phrases for Whisper, which transcribes whole recordings rather than a stream:
 * a phrase starts when the sound rises above the background and ends at a pause. While it goes on, it is handed over in
 * chunks ({@link SpeechChunk}): about every chunk length, at the nearest short pause between words, and at the latest at
 * the maximum length, when the next chunk repeats the last second so no word is lost. This is the only place that decides where
 * audio is cut. Pure, and not thread-safe.
 *
 * <p>It learns from the voice detector: when that finds no speech in a phrase (music, a TV in another room), sound
 * up to {@link #IGNORE_MARGIN} times as loud as that phrase is ignored, so it stops counting as speech and holding up
 * hands-free sending. That level fades (halving every {@link #IGNORE_HALF_LIFE_MILLIS}) in case the noise stops, is
 * only learnt from phrases long enough not to be a cough, and never rises past a share of the candidate's own speech.
 */
public class UtteranceDetector
{

    public static final int SAMPLE_RATE = SpeechToText.SAMPLE_RATE;
    public static final int FRAME_MILLIS = 20;
    public static final int FRAME_SAMPLES = SAMPLE_RATE * FRAME_MILLIS / 1000;

    /** Sound this long starts a phrase; shorter is a click. */
    public static final int START_FRAMES = frames(60);
    /** Kept from before the phrase was noticed, so its first sound isn't cut off. */
    public static final int PRE_ROLL_FRAMES = frames(300);
    /** A pause this long ends the phrase. */
    public static final int END_FRAMES = frames(900);
    /** A pause between words long enough to cut at: longer than the gap inside a "t" or "k". */
    public static final int SHORT_PAUSE_FRAMES = frames(160);
    /** How far before its length a chunk may be cut, when the nearest pause was there. */
    public static final int LOOK_BACK_FRAMES = frames(1500);
    /** Quieter than this share of the chunk's loudness is a pause, even over a noisy background. */
    public static final double PAUSE_SHARE = 0.12;
    /** What the chunk after a cut mid-speech repeats. */
    public static final int OVERLAP_FRAMES = frames(1000);
    /** A phrase with less sound than this is dropped: Whisper invents words for coughs and clicks. */
    public static final int MIN_VOICED_FRAMES = frames(160);

    /** Loudness (RMS, 0-1) that counts as speech: well above the background, and never below MIN_LEVEL. */
    public static final double MIN_LEVEL = 0.006;
    public static final double ABOVE_BACKGROUND = 3;
    public static final double MAX_BACKGROUND = 0.03;
    /** The background estimate drops to a quieter frame at once and rises slowly (doubling in about 5 s). */
    public static final double BACKGROUND_RISE = Math.pow(2, FRAME_MILLIS / 5000.0);

    public static final double IGNORE_MARGIN = 1.5;
    public static final int IGNORE_HALF_LIFE_MILLIS = 20_000;
    public static final double IGNORE_DECAY = Math.pow(2, -(double) FRAME_MILLIS / IGNORE_HALF_LIFE_MILLIS);
    public static final int MIN_IGNORED_FRAMES = frames(1000);
    public static final double IGNORE_SHARE_OF_SPEECH = 0.4;
    /** A phrase's loudness: this percentile of its frames, so its loud parts count, not its pauses. */
    public static final double PHRASE_LEVEL_PERCENTILE = 0.75;

    /** Speech quieter than this share of the candidate's is someone further away ({@link #leastSpeechLevel}). */
    public static final double DISTANT_SHARE = 0.2;
    /** What is known of the candidate's loudness fades, in case they moved back or changed microphone. */
    public static final int CANDIDATE_HALF_LIFE_MILLIS = 60_000;
    public static final double CANDIDATE_DECAY = Math.pow(2, -(double) FRAME_MILLIS / CANDIDATE_HALF_LIFE_MILLIS);

    private record Frame(float[] samples, double level, boolean loud)
    {
    }

    private final int chunkFrames;
    private final int maxFrames;
    private float[] rest = new float[0];
    /** The phrase so far, or the last moments before one. */
    private final List<Frame> buffer = new ArrayList<>();
    private double background = MIN_LEVEL / ABOVE_BACKGROUND;
    private int loudRun;
    private int quietRun;
    private int voiced;
    private boolean inPhrase;
    /** The phrase's start was handed over already, and whether the buffer starts with its last second. */
    private boolean continued;
    private boolean repeats;
    /** Frames taken so far. */
    private long taken;
    /** Sound up to IGNORE_MARGIN times this loud isn't speech (learnt from {@link #notSpeech}); fades over time. */
    private double ignored;
    /** How loud the candidate's speech was ({@link #speech}); 0 until known. */
    private double speechLevel;
    /** The loudest recent speech, which is the candidate's; fades over time. 0 until known. */
    private double candidateLevel;

    /**
     * @param chunkMillis from about this length a phrase is cut at the nearest short pause
     * @param maxMillis   at this length it is cut even mid-speech
     */
    public UtteranceDetector(int chunkMillis, int maxMillis)
    {
        chunkFrames = frames(chunkMillis);
        maxFrames = frames(maxMillis);
    }

    private static int frames(int millis)
    {
        return Math.round((float) millis / FRAME_MILLIS);
    }

    /** Whether a phrase is being spoken (including the pause that may end it). */
    public boolean speaking()
    {
        return inPhrase;
    }

    /** The last {@code millis} of the phrase being spoken, as far as there is that much; null when nothing is. */
    public float[] latest(int millis)
    {
        return inPhrase ? join(buffer.subList(Math.max(0, buffer.size() - frames(millis)), buffer.size())) : null;
    }

    /** Adds samples (-1 to 1); returns the chunks they completed. */
    public List<SpeechChunk> push(float[] samples)
    {
        float[] all = Arrays.copyOf(rest, rest.length + samples.length);
        System.arraycopy(samples, 0, all, rest.length, samples.length);
        List<SpeechChunk> done = new ArrayList<>();
        int at = 0;
        for (; at + FRAME_SAMPLES <= all.length; at += FRAME_SAMPLES)
        {
            SpeechChunk chunk = frame(Arrays.copyOfRange(all, at, at + FRAME_SAMPLES));
            if (chunk != null)
            {
                done.add(chunk);
            }
        }
        rest = Arrays.copyOfRange(all, at, all.length);
        return done;
    }

    /** The voice detector found speech in {@code phrase}: remember how loud the candidate speaks. */
    public void speech(float[] phrase)
    {
        speechLevel = phraseLevel(phrase);
        candidateLevel = Math.max(candidateLevel, speechLevel);
        ignored = Math.min(ignored, speechLevel * IGNORE_SHARE_OF_SPEECH);
    }

    /** How loud (RMS) speech must be to be the candidate's rather than a TV's or someone's across the room; 0 = any yet. */
    public double leastSpeechLevel()
    {
        return candidateLevel * DISTANT_SHARE;
    }

    /** The voice detector found no speech in {@code phrase} (music, a TV): ignore sound about that loud for a while. */
    public void notSpeech(float[] phrase)
    {
        if (phrase.length < MIN_IGNORED_FRAMES * FRAME_SAMPLES)
        {
            return;
        }
        double level = phraseLevel(phrase);
        if (speechLevel > 0)
        {
            level = Math.min(level, speechLevel * IGNORE_SHARE_OF_SPEECH);
        }
        ignored = Math.max(ignored, level);
    }

    /** Ends the phrase being spoken, if any, and returns it; null when there is none or it was too short. */
    public SpeechChunk flush()
    {
        return inPhrase ? finishPhrase() : null;
    }

    /** How loud a phrase is where it is loud (RMS, 0-1). */
    public static double phraseLevel(float[] phrase)
    {
        int count = phrase.length / FRAME_SAMPLES;
        if (count == 0)
        {
            return 0;
        }
        double[] levels = new double[count];
        for (int i = 0; i < count; i++)
        {
            levels[i] = rms(phrase, i * FRAME_SAMPLES, FRAME_SAMPLES);
        }
        Arrays.sort(levels);
        return levels[Math.min(count - 1, (int) Math.floor(count * PHRASE_LEVEL_PERCENTILE))];
    }

    private static double rms(float[] samples, int from, int length)
    {
        double sum = 0;
        for (int i = from; i < from + length; i++)
        {
            sum += samples[i] * samples[i];
        }
        return Math.sqrt(sum / length);
    }

    private SpeechChunk frame(float[] frame)
    {
        double level = rms(frame, 0, frame.length);
        boolean loud = level > Math.max(MIN_LEVEL, Math.max(background * ABOVE_BACKGROUND, ignored * IGNORE_MARGIN));
        ignored *= IGNORE_DECAY;
        candidateLevel *= CANDIDATE_DECAY;
        background = Math.min(MAX_BACKGROUND, Math.min(level, background * BACKGROUND_RISE));
        // Digital silence would leave nothing to rise from.
        background = Math.max(background, MIN_LEVEL / 10);

        buffer.add(new Frame(frame, level, loud));
        taken++;
        loudRun = loud ? loudRun + 1 : 0;
        quietRun = loud ? 0 : quietRun + 1;

        if (!inPhrase)
        {
            if (loudRun >= START_FRAMES)
            {
                inPhrase = true;
                voiced = loudRun;
            }
            else if (buffer.size() > PRE_ROLL_FRAMES)
            {
                buffer.removeFirst();
            }
            return null;
        }
        if (loud)
        {
            voiced++;
        }
        return quietRun >= END_FRAMES ? finishPhrase() : buffer.size() >= chunkFrames ? cutChunk() : null;
    }

    /** The end of a phrase is handed over even when it is only quiet, if its start was: then it is known to be over. */
    private SpeechChunk finishPhrase()
    {
        boolean sound = voiced >= MIN_VOICED_FRAMES;
        SpeechChunk chunk = sound || continued ? chunk(buffer.size(), sound, End.SILENCE) : null;
        buffer.clear();
        inPhrase = false;
        continued = false;
        repeats = false;
        loudRun = 0;
        quietRun = 0;
        voiced = 0;
        return chunk;
    }

    /** Cuts at the nearest short pause; null while there is none and the chunk may still grow. */
    private SpeechChunk cutChunk()
    {
        int pause = shortPause();
        if (pause < 0 && buffer.size() < maxFrames)
        {
            return null;
        }
        int cut = pause < 0 ? buffer.size() : pause;
        SpeechChunk chunk = chunk(cut, voiced(buffer.subList(0, cut)) >= MIN_VOICED_FRAMES,
                pause < 0 ? End.MID_SPEECH : End.SHORT_PAUSE);
        buffer.subList(0, pause < 0 ? cut - OVERLAP_FRAMES : cut).clear();
        voiced = voiced(buffer);
        continued = true;
        repeats = pause < 0;
        return chunk;
    }

    /** The middle of the latest short pause; -1 for none. Before the chunk's length was reached none was looked for. */
    private int shortPause()
    {
        double[] levels = buffer.stream().mapToDouble(Frame::level).sorted().toArray();
        double quiet = levels[(int) (levels.length * PHRASE_LEVEL_PERCENTILE)] * PAUSE_SHARE;
        int earliest = buffer.size() == chunkFrames ? chunkFrames - LOOK_BACK_FRAMES
                : buffer.size() - SHORT_PAUSE_FRAMES;
        int run = 0;
        for (int i = buffer.size() - 1; i >= earliest; i--)
        {
            Frame frame = buffer.get(i);
            run = !frame.loud() || frame.level() < quiet ? run + 1 : 0;
            if (run == SHORT_PAUSE_FRAMES)
            {
                return i + SHORT_PAUSE_FRAMES / 2;
            }
        }
        return -1;
    }

    private SpeechChunk chunk(int frames, boolean sound, End end)
    {
        return new SpeechChunk(join(buffer.subList(0, frames)), (taken - buffer.size()) * FRAME_MILLIS, sound, repeats, end);
    }

    private static int voiced(List<Frame> frames)
    {
        return (int) frames.stream().filter(Frame::loud).count();
    }

    private static float[] join(List<Frame> frames)
    {
        float[] samples = new float[frames.size() * FRAME_SAMPLES];
        for (int i = 0; i < frames.size(); i++)
        {
            System.arraycopy(frames.get(i).samples(), 0, samples, i * FRAME_SAMPLES, FRAME_SAMPLES);
        }
        return samples;
    }
}
