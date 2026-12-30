package com.mockinterviewer.speech;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Rejects text nobody said. Given noise, Whisper writes something anyway: the prompt it was given (so the interview
 * question comes back as if the candidate had read it out), a stock line from its training videos ("Thank you."), a
 * loop, or more words than the time allows. The voice detector stops most such audio before it is transcribed; this
 * catches what gets through. Pure, so it needs no server.
 */
public final class TranscriptGuard
{

    /** Nobody speaks faster than this, plus a few words' slack for where the detector cuts. */
    public static final double MAX_WORDS_PER_SECOND = 6;
    public static final int SPARE_WORDS = 3;
    /** Shorter copies of the prompt are left alone: answers share words with their question. */
    public static final int MIN_ECHO_WORDS = 4;
    /** The words said must come back at least this much without the prompt, or it was an echo. */
    public static final double ECHO_AGREEMENT = 0.5;
    /** A phrase of up to {@link #MAX_LOOP_WORDS} words said this often in a row is a loop. */
    public static final int LOOP_REPEATS = 6;
    public static final int MAX_LOOP_WORDS = 6;
    /** A stock phrase is believed when it was this clearly speech. */
    public static final double CLEAR_CONFIDENCE = 0.85;
    public static final int CLEAR_MILLIS = 350;

    /** What Whisper writes for near-silence but people also say: kept when the audio was clearly speech. */
    public static final Set<String> STOCK = Set.of("thank you", "thank you very much", "thank you so much",
            "you", "bye", "bye bye", "oh", "hmm", "mm", "mmhm", "uh", "um", "the end", "amen");
    /** Video outros and subtitle credits: never an answer. */
    public static final Set<String> OUTROS = Set.of("thanks for watching", "thank you for watching",
            "thank you for watching this video", "please subscribe", "please subscribe to my channel",
            "like and subscribe", "dont forget to subscribe", "see you next time", "see you in the next video",
            "ill see you in the next video", "subtitles by the amara org community", "transcription by castingwords",
            "music", "applause", "silence", "blank audio");

    private static final Pattern NOT_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern LETTER_RUN = Pattern.compile("(\\p{L})\\1{7,}", Pattern.CASE_INSENSITIVE);

    private TranscriptGuard()
    {
    }

    /**
     * How sure the voice detector was of the audio behind a transcript.
     *
     * @param speechMillis how much speech it found
     * @param confidence   its average speech probability (0-1) there
     */
    public record Evidence(int speechMillis, double confidence)
    {
        /** Certainly someone speaking, whatever the service made of it. */
        public boolean clear()
        {
            return confidence >= CLEAR_CONFIDENCE && speechMillis >= CLEAR_MILLIS;
        }
    }

    /**
     * @param text          what the service wrote
     * @param prompt        what it was told beforehand; blank for none
     * @param evidence      null when the audio wasn't checked: only the text itself is judged
     * @param withoutPrompt transcribes the same audio again without the prompt; only called for a suspected echo
     * @return why the text can't be what was said; null when it is fine
     */
    public static String problem(String text, String prompt, Evidence evidence, Supplier<String> withoutPrompt)
    {
        List<String> words = words(text);
        if (words.isEmpty())
        {
            return "no words";
        }
        if (LETTER_RUN.matcher(text).find() || loops(words))
        {
            return "a loop";
        }
        String plain = String.join(" ", words);
        if (OUTROS.contains(plain))
        {
            return "a video outro";
        }
        if (evidence != null)
        {
            if (words.size() > SPARE_WORDS + MAX_WORDS_PER_SECOND * evidence.speechMillis() / 1000)
            {
                return "more words than the time allows";
            }
            if (STOCK.contains(plain) && !evidence.clear())
            {
                return "a stock phrase for unclear audio";
            }
        }
        if (words.size() >= MIN_ECHO_WORDS && (" " + String.join(" ", words(prompt)) + " ").contains(" " + plain + " ")
                && agreement(words, words(withoutPrompt.get())) < ECHO_AGREEMENT)
        {
            return "an echo of the prompt";
        }
        return null;
    }

    static List<String> words(String text)
    {
        String clean = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("['’]", "");
        return Arrays.stream(NOT_WORDS.split(clean)).filter(w -> !w.isEmpty()).toList();
    }

    private static boolean loops(List<String> words)
    {
        for (int length = 1; length <= MAX_LOOP_WORDS; length++)
        {
            int same = 0;
            for (int i = length; i < words.size(); i++)
            {
                same = words.get(i).equals(words.get(i - length)) ? same + 1 : 0;
                if (same >= length * (LOOP_REPEATS - 1))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** The share of {@code words} that are also in {@code other}. */
    private static double agreement(List<String> words, Collection<String> other)
    {
        Set<String> heard = new HashSet<>(other);
        return (double) words.stream().filter(heard::contains).count() / words.size();
    }
}
