package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class WhisperPromptTest
{

    @Test
    void writesTheLeastImportantTermsFirstAndEndsWithTheQuestion()
    {
        assertThat(WhisperPrompt.build(List.of(List.of("Nikolai", "Acme"), List.of("Ledgerly", "acme"),
                List.of("Kafka", "Redis")), "  How would   you shard it? ", ""))
                .isEqualTo("Redis, Kafka, Ledgerly, Acme, Nikolai. How would you shard it?");
        assertThat(WhisperPrompt.build(List.of(List.of("Kafka")), null, "")).isEqualTo("Kafka.");
        assertThat(WhisperPrompt.build(List.of(List.of(" ", "")), "Why?", null)).isEqualTo("Why?");
        assertThat(WhisperPrompt.build(List.of(), null, "")).isEmpty();
    }

    @Test
    void staysWithinWhispersPromptKeepingTheMostImportantTerms()
    {
        List<String> names = IntStream.range(0, 100).mapToObj(i -> "name" + i).toList();
        List<String> common = IntStream.range(0, 200).mapToObj(i -> "common" + i).toList();

        String prompt = WhisperPrompt.build(List.of(names, common), "word ".repeat(200), "");

        assertThat(prompt.length()).isLessThanOrEqualTo(WhisperPrompt.MAX_CHARS);
        assertThat(prompt).contains("name0. word").doesNotContain("common");
        assertThat(prompt).endsWith("word");
    }

    @Test
    void endsWithWhatWasSaidJustBeforeWithinTheSameLimit()
    {
        assertThat(WhisperPrompt.build(List.of(List.of("Kafka")), "Why?", "I'd shard it by")).isEqualTo("Kafka. Why? I'd shard it by");
        List<String> names = IntStream.range(0, 300).mapToObj(i -> "name" + i).toList();
        assertThat(WhisperPrompt.build(List.of(names), "word ".repeat(200), "said ".repeat(40)).length())
                .isLessThanOrEqualTo(WhisperPrompt.MAX_CHARS);
    }
}
