package com.mockinterviewer.speech;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Words likely to come up in a dictation ({@link DictationVocabulary}), so the speech-to-text service recognises them:
 * Whisper reads them as a prompt, Azure as a phrase list.
 *
 * @param tiers    names and terms, most important tier first
 * @param question the question being answered, if any
 */
public record Vocabulary(List<List<String>> tiers, String question)
{

    public static final Vocabulary NONE = new Vocabulary(List.of(), null);

    /** Whisper's initial prompt. */
    public String whisperPrompt()
    {
        return WhisperPrompt.build(tiers, question);
    }

    /** Every name and term, most important first, each once, at most {@code max}. */
    public List<String> phrases(int max)
    {
        Set<String> phrases = new LinkedHashSet<>();
        tiers.stream().flatMap(List::stream).filter(Objects::nonNull).map(String::strip).filter(p -> !p.isEmpty())
                .forEach(phrases::add);
        return phrases.stream().limit(max).toList();
    }
}
