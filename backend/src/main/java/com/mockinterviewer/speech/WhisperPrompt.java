package com.mockinterviewer.speech;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Builds Whisper's initial prompt: text it reads as what came just before the phrase, so names in it are recognised
 * and spelled that way. Whisper keeps only the last ~220 tokens of a prompt, so terms are taken most important first
 * until the prompt is full, then written least important first, ending with the question being answered and
 * what was said just before, which the audio goes on from. Pure, so it
 * needs no server.
 */
public final class WhisperPrompt
{

    /** About 220 tokens of English; anything earlier would be cut by Whisper anyway. */
    public static final int MAX_CHARS = 900;
    public static final int MAX_QUESTION_CHARS = 400;
    /** Between terms. */
    public static final String SEPARATOR = ", ";

    private WhisperPrompt()
    {
    }

    /**
     * @param tiers    groups of terms, the most important group first and each group's most important term first; a
     *                 term in several groups counts in the first
     * @param question what the candidate is answering; null when nothing is asked
     * @param said     the end of what was said before this audio; blank for nothing
     * @return the prompt; empty when there is nothing to tell Whisper
     */
    public static String build(List<List<String>> tiers, String question, String said)
    {
        String asked = shorten(question == null ? "" : question.strip().replaceAll("\\s+", " "), MAX_QUESTION_CHARS);
        String before = said == null ? "" : said.strip();
        int budget = MAX_CHARS - asked.length() - before.length() - 3;
        Set<String> seen = new HashSet<>();
        List<String> taken = new ArrayList<>();
        int used = 0;
        for (List<String> tier : tiers)
        {
            for (String raw : tier)
            {
                String term = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
                if (term.isEmpty() || used + term.length() + SEPARATOR.length() > budget
                        || !seen.add(term.toLowerCase(Locale.ROOT)))
                {
                    continue;
                }
                taken.add(term);
                used += term.length() + SEPARATOR.length();
            }
        }
        Collections.reverse(taken);
        String glossary = String.join(SEPARATOR, taken);
        return Stream.of(glossary.isEmpty() ? "" : glossary + ".", asked, before).filter(p -> !p.isEmpty())
                .collect(Collectors.joining(" "));
    }

    /** The start of the text, cut at a word. */
    private static String shorten(String text, int max)
    {
        if (text.length() <= max)
        {
            return text;
        }
        int cut = text.lastIndexOf(' ', max);
        return text.substring(0, cut > 0 ? cut : max);
    }
}
