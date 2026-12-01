package com.mockinterviewer.design;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.problem.AttemptStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DesignSelectorTest
{

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final List<DesignProblem> CATALOG = List.of(
            problem("cache", List.of("Caching")),
            problem("feed", List.of("Caching", "Event-Driven Architecture"), "meta"),
            problem("queue", List.of("Messaging & Queues")));

    private static DesignProblem problem(String slug, List<String> topics, String... companies)
    {
        return new DesignProblem(slug, slug, null, null, "Design " + slug + ".", topics, Arrays.asList(companies), null, null,
                null, null, null, null, null);
    }

    private static DesignAttempt attempt(String slug, AttemptStatus status, Integer score, Duration ago)
    {
        return new DesignAttempt(slug, 1L, "alex", status, score, NOW.minus(ago));
    }

    private static List<String> pick(Map<String, DesignSelector.History> history, Set<String> tags,
            String... topics)
    {
        return new DesignSelector(CATALOG, history, tags, new Random(3), NOW).pick(Arrays.asList(topics)).stream()
                .map(p -> p.problem().slug()).toList();
    }

    @Test
    void prefersTheSlotTopicThenTheCompanyTag()
    {
        assertThat(pick(Map.of(), Set.of("meta"), "Caching")).containsExactly("feed");
        assertThat(pick(Map.of(), Set.of(), "Messaging & Queues")).containsExactly("queue");
        assertThat(pick(Map.of(), Set.of("meta"), (String) null)).containsExactly("feed");
    }

    @Test
    void neverRepeatsAProblemInOneRound()
    {
        assertThat(pick(Map.of(), Set.of(), "Caching", "Caching")).containsExactlyInAnyOrder("cache", "feed");
    }

    @Test
    void avoidsRecentAndWellDoneProblems()
    {
        Map<String, DesignSelector.History> history = DesignSelector.history(List.of(
                attempt("feed", AttemptStatus.ANSWERED, 3, Duration.ofDays(2)),     // seen this week
                attempt("cache", AttemptStatus.ANSWERED, 8, Duration.ofDays(30)))); // done well recently
        assertThat(pick(history, Set.of("meta"), "Caching")).containsExactly("queue");
        // Not reached doesn't count as seen.
        Map<String, DesignSelector.History> unreached = DesignSelector.history(List.of(
                attempt("feed", AttemptStatus.NOT_REACHED, null, Duration.ofDays(1))));
        assertThat(new DesignSelector(CATALOG, unreached, Set.of(), new Random(1), NOW).excluded(CATALOG.get(1)))
                .isFalse();
    }

    @Test
    void fallsBackToExcludedProblemsWhenNothingElseIsLeft()
    {
        Map<String, DesignSelector.History> history = DesignSelector.history(List.of(
                attempt("cache", AttemptStatus.ANSWERED, 9, Duration.ofDays(1)),
                attempt("feed", AttemptStatus.ANSWERED, 9, Duration.ofDays(5)),
                attempt("queue", AttemptStatus.ANSWERED, 9, Duration.ofDays(3))));
        // The one seen longest ago.
        assertThat(pick(history, Set.of(), (String) null)).containsExactly("feed");
    }
}
