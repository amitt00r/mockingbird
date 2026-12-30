package com.mockinterviewer.speech;

import com.mockinterviewer.speech.SpeechChunk.End;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Joins the texts of consecutive chunks as if the speech had never been cut. A service treats every recording as whole
 * sentences, so a chunk that ends in the middle of one comes back with a full stop: that is taken off, and given back
 * only when the next chunk starts a new sentence or nothing follows. When a chunk was cut mid-speech, its last words are
 * held until the next one, which starts with the same second of audio, and the words in both are written once. Pure,
 * and not thread-safe.
 */
public class TranscriptJoiner
{

    /** Held after a cut mid-speech: more words than fit in the overlap. */
    public static final int HELD_WORDS = 8;
    /** Either side of the overlap may have this many words the other didn't get: the cut garbles the word it hits. */
    public static final int MAX_GARBLED = 2;
    /** Words this long also match when one is the start of the other ("steady-", "steadily"). */
    public static final int MIN_PREFIX_CHARS = 3;
    /** How much of what was said the service is told, in characters: a sentence or two. */
    public static final int CONTEXT_CHARS = 200;

    private static final Pattern MADE_UP_END = Pattern.compile("(?:\\.{1,3}|\u2026|-+)$");
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private List<String> held = List.of();
    /** Taken off the end of the last chunk's text. */
    private String stop = "";
    private String said = "";

    /**
     * @param text  the chunk's transcript; "" when it had none
     * @param chunk what it was transcribed from; every chunk must be passed, in order
     * @return what to add to the text now. It starts with punctuation when that belongs to the text before
     */
    public String next(String text, SpeechChunk chunk)
    {
        List<String> heard = text.isBlank() ? List.of() : List.of(text.strip().split("\\s+"));
        List<String> words = new ArrayList<>(chunk.repeats() ? merged(held, heard) : concat(held, heard));
        boolean newSentence = heard.isEmpty() || held.isEmpty() && startsSentence(heard.getFirst());
        String before = held.isEmpty() && newSentence ? stop : "";
        if (heard.isEmpty() && !held.isEmpty())
        {
            words.set(words.size() - 1, words.getLast() + stop);
        }
        held = List.of();
        stop = "";
        if (chunk.end() != End.SILENCE && !heard.isEmpty())
        {
            String last = words.removeLast();
            String bare = MADE_UP_END.matcher(last).replaceFirst("");
            stop = last.equals(bare + ".") ? "." : "";
            if (!bare.isEmpty())
            {
                words.add(bare);
            }
            if (chunk.end() == End.MID_SPEECH)
            {
                int from = Math.max(0, words.size() - HELD_WORDS);
                held = List.copyOf(words.subList(from, words.size()));
                words = words.subList(0, from);
            }
        }
        String joined = before + (before.isEmpty() || words.isEmpty() ? "" : " ") + String.join(" ", words);
        said = (said + (before.isEmpty() ? " " : "") + joined).strip();
        said = said.substring(Math.max(0, said.length() - 2 * CONTEXT_CHARS));
        return joined;
    }

    /**
     * The end of what was said so far, for the service to read as what came just before; "" at the start. Held words
     * are left out: the next chunk says them again, and a service told they were said already may skip them.
     */
    public String context()
    {
        if (said.length() <= CONTEXT_CHARS)
        {
            return said;
        }
        String end = said.substring(said.length() - CONTEXT_CHARS);
        return end.substring(end.indexOf(' ') + 1);
    }

    /** {@code before} up to where the two overlap, then {@code after} from there: it heard those words whole. */
    static List<String> merged(List<String> before, List<String> after)
    {
        int bestLength = 0;
        int bestGarbled = 0;
        int keep = 0;
        int from = 0;
        for (int i = 0; i < before.size(); i++)
        {
            for (int j = 0; j < Math.min(after.size(), MAX_GARBLED + 1); j++)
            {
                int length = 0;
                while (i + length < before.size() && j + length < after.size()
                        && alike(before.get(i + length), after.get(j + length)))
                {
                    length++;
                }
                int tail = before.size() - i - length;
                boolean overlap = length >= 2 && tail <= MAX_GARBLED || length == 1 && tail <= 1 && j <= 1;
                if (overlap && (length > bestLength || length == bestLength && tail + j < bestGarbled))
                {
                    bestLength = length;
                    bestGarbled = tail + j;
                    keep = i;
                    from = j;
                }
            }
        }
        return bestLength == 0 ? concat(before, after)
                : concat(before.subList(0, keep), after.subList(from, after.size()));
    }

    private static List<String> concat(List<String> a, List<String> b)
    {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    private static boolean alike(String a, String b)
    {
        String x = bare(a);
        String y = bare(b);
        if (x.isEmpty() || y.isEmpty())
        {
            return false;
        }
        return x.equals(y) || Math.min(x.length(), y.length()) >= MIN_PREFIX_CHARS && (x.startsWith(y) || y.startsWith(x));
    }

    private static String bare(String word)
    {
        return NOT_WORD.matcher(word.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    /** Whether the service took this for the start of a sentence; "I" is a capital anywhere. */
    private static boolean startsSentence(String word)
    {
        return Character.isUpperCase(word.codePointAt(0)) && !Arrays.asList("i", "im", "ive", "id", "ill").contains(bare(word));
    }
}
