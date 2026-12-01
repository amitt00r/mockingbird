package com.mockinterviewer.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProblemSelectorTest
{

    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final Set<Difficulty> MEDIUM = Set.of(Difficulty.MEDIUM);

    private final Problem trees = problem(1, "trees", Difficulty.MEDIUM, Concept.TREE, "google");
    private final Problem graphs = problem(2, "graphs", Difficulty.MEDIUM, Concept.GRAPH);
    private final Problem heaps = problem(3, "heaps", Difficulty.HARD, Concept.HEAP);
    private final Problem moreTrees = problem(4, "more-trees", Difficulty.MEDIUM, Concept.TREE);
    private final List<Problem> catalog = List.of(trees, graphs, heaps, moreTrees);

    @Test
    void solvedWellMeansSixOutOfTenOrEveryTestPassed()
    {
        assertThat(attempt(trees, 6, null, null, 1).solvedWell()).isTrue();
        assertThat(attempt(trees, 5, null, null, 1).solvedWell()).isFalse();
        assertThat(attempt(trees, 3, 8, 8, 1).solvedWell()).as("working code counts").isTrue();
        assertThat(attempt(trees, 3, 7, 8, 1).solvedWell()).isFalse();
        assertThat(attempt(trees, null, 0, 0, 1).solvedWell()).as("no tests run").isFalse();
    }

    @Test
    void excludesProblemsSolvedWellWithinThreeMonthsAndAnyAskedWithinAWeek()
    {
        Map<Long, ProblemSelector.History> history = ProblemSelector.history(List.of(
                attempt(trees, 9, null, null, 80),       // solved well 80 days ago: still out
                attempt(graphs, 2, null, null, 3),       // poor, but 3 days ago: cooling down
                attempt(moreTrees, 9, null, null, 100)), // solved well, but over three months ago: back in
                NOW);

        assertThat(history.get(trees.getId()).excluded()).isTrue();
        assertThat(history.get(graphs.getId()).excluded()).isTrue();
        assertThat(history.get(moreTrees.getId()).excluded()).isFalse();
        assertThat(pick(history, Set.of(), slot(MEDIUM))).containsExactly(moreTrees);

        // A poor attempt more than a week ago is fine again; one never reached never counted.
        Map<Long, ProblemSelector.History> later = ProblemSelector.history(List.of(
                attempt(graphs, 2, null, null, 8),
                withStatus(attempt(trees, null, null, null, 1), AttemptStatus.NOT_REACHED)), NOW);
        assertThat(later.get(graphs.getId()).excluded()).isFalse();
        assertThat(later).doesNotContainKey(trees.getId());
    }

    @Test
    void prefersTheCompanysProblemsThenUnseenOnesThenLowScores()
    {
        assertThat(pick(Map.of(), Set.of("google"), slot(MEDIUM))).containsExactly(trees);

        Map<Long, ProblemSelector.History> history = ProblemSelector.history(List.of(
                attempt(trees, 4, null, null, 30), attempt(moreTrees, 2, null, null, 30)), NOW);
        assertThat(pick(history, Set.of(), slot(MEDIUM))).as("never attempted first").containsExactly(graphs);
        assertThat(pick(history, Set.of(), new ProblemSelector.Slot(Set.of(Concept.TREE), MEDIUM)))
                .as("then the lowest best score").containsExactly(moreTrees);
    }

    @Test
    void spreadsConceptsAndLoosensRatherThanComingUpEmpty()
    {
        // Two tree slots: the second widens past "a different main concept" only because it has to.
        assertThat(pick(Map.of(), Set.of("google"), new ProblemSelector.Slot(Set.of(Concept.TREE), MEDIUM),
                new ProblemSelector.Slot(Set.of(Concept.TREE), MEDIUM))).containsExactly(trees, moreTrees);
        // A medium-only slot with no medium left takes another difficulty.
        Map<Long, ProblemSelector.History> history = ProblemSelector.history(List.of(
                attempt(trees, 9, null, null, 10), attempt(graphs, 9, null, null, 10),
                attempt(moreTrees, 9, null, null, 10)), NOW);
        assertThat(pick(history, Set.of(), slot(MEDIUM))).containsExactly(heaps);
        // Everything excluded: the least recently solved comes back rather than nothing.
        Map<Long, ProblemSelector.History> all = ProblemSelector.history(List.of(
                attempt(trees, 9, null, null, 10), attempt(graphs, 9, null, null, 20),
                attempt(moreTrees, 9, null, null, 5), attempt(heaps, 9, null, null, 2)), NOW);
        assertThat(pick(all, Set.of(), slot(MEDIUM))).containsExactly(graphs);
        // A topic the catalog has nothing for falls back to any concept.
        assertThat(pick(Map.of(), Set.of(), new ProblemSelector.Slot(Set.of(Concept.TRIE), MEDIUM))).hasSize(1);
    }

    private List<Problem> pick(Map<Long, ProblemSelector.History> history, Set<String> tags,
            ProblemSelector.Slot... slots)
    {
        return new ProblemSelector(catalog, history, tags, new Random(7)).pick(List.of(slots)).stream()
                .map(ProblemSelector.Pick::problem).toList();
    }

    private static ProblemSelector.Slot slot(Set<Difficulty> difficulties)
    {
        return new ProblemSelector.Slot(Set.of(), difficulties);
    }

    private static Problem problem(long id, String slug, Difficulty difficulty, Concept concept, String... companies)
    {
        Problem p = new Problem(slug);
        p.update(slug, difficulty, ProblemKind.FUNCTION, concept, EnumSet.of(concept), Set.of(companies));
        set(p, "id", id);
        return p;
    }

    private static ProblemAttempt attempt(Problem p, Integer score, Integer passed, Integer total, int daysAgo)
    {
        return new ProblemAttempt(p, 1L, 1L, "alex", null, AttemptStatus.ANSWERED, score, passed, total, 0, null,
                NOW.minus(Duration.ofDays(daysAgo)));
    }

    private static ProblemAttempt withStatus(ProblemAttempt a, AttemptStatus status)
    {
        set(a, "status", status);
        return a;
    }

    private static void set(Object target, String field, Object value)
    {
        try
        {
            Field f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        }
        catch (ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }
}
