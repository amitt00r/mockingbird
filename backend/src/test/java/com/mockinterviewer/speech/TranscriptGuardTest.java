package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.speech.TranscriptGuard.Evidence;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TranscriptGuardTest
{

    private static final String QUESTION =
            "Can you walk me through how you would find the longest substring without repeating characters?";
    private static final String PROMPT = "heapify, memoization, Priya Sharma. " + QUESTION;
    private static final Evidence CLEAR = new Evidence(5_000, 0.97);
    private static final Evidence UNCLEAR = new Evidence(300, 0.7);
    private static final Supplier<String> NOT_ASKED = () ->
    {
        throw new AssertionError("should not transcribe again");
    };

    private static String problem(String text, Evidence evidence)
    {
        return TranscriptGuard.problem(text, PROMPT, evidence, NOT_ASKED);
    }

    @Test
    void rejectsTheQuestionWrittenBackForNoise()
    {
        // What Whisper really does with typing: the prompt's end with it, something else without.
        assertThat(TranscriptGuard.problem(QUESTION, PROMPT, CLEAR, () -> "Clip, clip, clip.")).contains("echo");
        assertThat(TranscriptGuard.problem("heapify, memoization, Priya Sharma", PROMPT, CLEAR, () -> "")).contains("echo");
    }

    @Test
    void keepsTheQuestionWhenTheCandidateReallyReadsItOut()
    {
        assertThat(TranscriptGuard.problem(QUESTION, PROMPT, CLEAR,
                () -> "Can you walk me through how you'd find the longest substring without repeating characters")).isNull();
    }

    @Test
    void keepsAnswersThatReuseTheQuestionsWords()
    {
        assertThat(problem("To find the longest substring without repeating characters I'd use a sliding window.", CLEAR))
                .isNull();
        assertThat(problem("Repeating characters.", CLEAR)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"!", "...", " . ", "♪", ""})
    void rejectsTextWithoutWords(String text)
    {
        assertThat(problem(text, CLEAR)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mmmmmmmmmmmmmmmmmmm", "you you you you you you you",
            "I don't know. I don't know. I don't know. I don't know. I don't know. I don't know."})
    void rejectsLoops(String text)
    {
        assertThat(problem(text, CLEAR)).isEqualTo("a loop");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Thanks for watching!", "Please subscribe to my channel.", "[Music]"})
    void rejectsVideoOutrosHoweverClear(String text)
    {
        assertThat(problem(text, CLEAR)).isNotNull();
    }

    @Test
    void believesAStockPhraseOnlyWhenItWasClearlySpoken()
    {
        assertThat(problem("Thank you.", UNCLEAR)).isNotNull();
        assertThat(problem("Thank you.", new Evidence(700, 0.95))).isNull();
    }

    @Test
    void rejectsMoreWordsThanTheTimeAllows()
    {
        assertThat(problem("I think we should probably start by sharding the user table", UNCLEAR)).contains("more words");
        assertThat(problem("I think we should probably start by sharding the user table", new Evidence(2_500, 0.9))).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Yes.", "No, no, no.", "O(n log n)", "42"})
    void keepsShortAnswers(String text)
    {
        assertThat(problem(text, new Evidence(400, 0.7))).isNull();
    }

    @Test
    void judgesOnlyTheTextWhenTheAudioWasNotChecked()
    {
        assertThat(problem("Thank you.", null)).isNull();
        assertThat(problem("Thanks for watching.", null)).isNotNull();
    }
}
