package com.mockinterviewer.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.DesignReview;
import com.mockinterviewer.interview.QuestionTopics;
import com.mockinterviewer.interview.QuestionTopics.QuestionFacts;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.progress.ProgressCalculator.ScoredInterview;
import com.mockinterviewer.progress.ProgressCalculator.ScoredQuestion;
import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import com.mockinterviewer.progress.ProgressDtos.RoundProgress;
import com.mockinterviewer.progress.ProgressDtos.TopicProgress;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressCalculatorTest
{

    private static final Instant DAY1 = Instant.parse("2026-11-01T10:00:00Z");
    private static final Instant DAY2 = Instant.parse("2026-11-02T10:00:00Z");

    @Test
    void listsEveryRoundTypeEvenWithoutInterviews()
    {
        ProgressDashboard dashboard = ProgressCalculator.build(List.of());

        assertThat(dashboard.rounds()).extracting(RoundProgress::roundType).containsExactly(RoundType.values());
        assertThat(dashboard.rounds()).allSatisfy(r ->
        {
            assertThat(r.interviews()).isZero();
            assertThat(r.averageScore()).isNull();
            assertThat(r.topics()).isEmpty();
        });
    }

    @Test
    void averagesEachTopicAcrossInterviewsWithSkipsAsZeroAndMergesSpellings()
    {
        ProgressDashboard dashboard = ProgressCalculator.build(List.of(
                new ScoredInterview(RoundType.CODING, 60, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Dynamic Programming"), false, 6),
                        new ScoredQuestion(List.of("Graphs"), true, 0))),
                new ScoredInterview(RoundType.CODING, 85, DAY2, null, List.of(
                        new ScoredQuestion(List.of("dynamic programming"), false, 9),
                        new ScoredQuestion(List.of(), false, 7))),
                new ScoredInterview(RoundType.STANDARD, 40, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Spring Boot"), false, 4)))));

        RoundProgress coding = round(dashboard, RoundType.CODING);
        assertThat(coding.interviews()).isEqualTo(2);
        assertThat(coding.averageScore()).isEqualTo(73);
        assertThat(coding.bestScore()).isEqualTo(85);
        assertThat(coding.questions()).isEqualTo(4);
        assertThat(coding.topics()).extracting(TopicProgress::topic)
                .containsExactly("Dynamic Programming", "Graphs", ProgressCalculator.NO_TOPIC);

        TopicProgress dp = coding.topics().getFirst();
        assertThat(dp.questions()).isEqualTo(2);
        assertThat(dp.averageScore()).isEqualTo(7.5);
        assertThat(dp.bestScore()).isEqualTo(9);
        assertThat(dp.latestScore()).isEqualTo(9);
        assertThat(dp.lastPractised()).isEqualTo(DAY2);

        TopicProgress graphs = coding.topics().get(1);
        assertThat(graphs.skipped()).isEqualTo(1);
        assertThat(graphs.answered()).isZero();
        assertThat(graphs.averageScore()).isEqualTo(0.0);

        assertThat(round(dashboard, RoundType.STANDARD).topics()).singleElement()
                .extracting(TopicProgress::averageScore).isEqualTo(4.0);
        assertThat(round(dashboard, RoundType.STANDARD).phases()).isEmpty();
    }

    @Test
    void countsAnInterviewAndItsReattemptsOnceAtTheirBest()
    {
        Instant day3 = Instant.parse("2026-11-03T10:00:00Z");
        ProgressDashboard dashboard = ProgressCalculator.build(List.of(
                new ScoredInterview(1L, RoundType.STANDARD, 50, DAY1, null, List.of(
                        new ScoredQuestion(1, List.of("Spring Boot"), false, 8),
                        new ScoredQuestion(2, List.of("Dynamic Programming"), true, 0))),
                new ScoredInterview(1L, RoundType.STANDARD, 70, DAY2, null, List.of(
                        new ScoredQuestion(1, List.of("Spring Boot"), false, 4),
                        new ScoredQuestion(2, List.of("Dynamic Programming"), false, 6))),
                new ScoredInterview(1L, RoundType.STANDARD, 60, day3, null, List.of(
                        new ScoredQuestion(1, List.of("Spring Boot"), false, 5))),
                new ScoredInterview(2L, RoundType.STANDARD, 30, DAY1, null, List.of(
                        new ScoredQuestion(1, List.of("Spring Boot"), false, 3)))));

        RoundProgress standard = round(dashboard, RoundType.STANDARD);
        assertThat(standard.interviews()).isEqualTo(2);
        assertThat(standard.averageScore()).isEqualTo(50);
        assertThat(standard.bestScore()).isEqualTo(70);
        assertThat(standard.questions()).isEqualTo(3);

        TopicProgress dp = standard.topics().getFirst();
        assertThat(dp.topic()).isEqualTo("Dynamic Programming");
        assertThat(dp.averageScore()).as("the reattempt's 6, not the original's skip").isEqualTo(6.0);
        assertThat(dp.skipped()).isZero();

        TopicProgress spring = standard.topics().get(1);
        assertThat(spring.questions()).as("one question per interview").isEqualTo(2);
        assertThat(spring.averageScore()).as("best of 8, 4, 5 → 8, and 3").isEqualTo(5.5);
        assertThat(spring.lastPractised()).isEqualTo(day3);
    }

    @Test
    void averagesDesignPhasesOverInterviewsThatReachedThem()
    {
        DesignReview first = new DesignReview(List.of(new DesignReview.PhaseReview(DesignPhase.SCOPE, 8, ""),
                new DesignReview.PhaseReview(DesignPhase.DEEP_DIVE, null, "")), List.of());
        DesignReview second = new DesignReview(List.of(new DesignReview.PhaseReview(DesignPhase.SCOPE, 5, ""),
                new DesignReview.PhaseReview(DesignPhase.DEEP_DIVE, 6, "")), List.of());

        RoundProgress design = round(ProgressCalculator.build(List.of(
                new ScoredInterview(RoundType.SYSTEM_DESIGN, 70, DAY1, first,
                        List.of(new ScoredQuestion(List.of("High-Level System Design"), false, 7))),
                new ScoredInterview(RoundType.SYSTEM_DESIGN, 50, DAY2, second,
                        List.of(new ScoredQuestion(List.of("High-Level System Design"), false, 5))))),
                RoundType.SYSTEM_DESIGN);

        assertThat(design.phases()).hasSize(DesignPhase.values().length);
        assertThat(design.phases().get(0).averageScore()).isEqualTo(6.5);
        assertThat(design.phases().get(0).reached()).isEqualTo(2);
        assertThat(design.phases().get(1).averageScore()).isNull();
        assertThat(design.phases().get(2).averageScore()).isEqualTo(6.0);
        assertThat(design.phases().get(2).reached()).isEqualTo(1);
    }

    @Test
    void countsAQuestionUnderEachOfItsCategoriesButOnceInTheTotal()
    {
        RoundProgress design = round(ProgressCalculator.build(List.of(
                new ScoredInterview(RoundType.SYSTEM_DESIGN, 70, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Caching", "Scalability & Performance", "caching"), false, 7))),
                new ScoredInterview(RoundType.SYSTEM_DESIGN, 40, DAY2, null, List.of(
                        new ScoredQuestion(List.of("Caching"), false, 4))))),
                RoundType.SYSTEM_DESIGN);

        assertThat(design.questions()).isEqualTo(2);
        assertThat(design.topics()).extracting(TopicProgress::topic)
                .containsExactly("Caching", "Scalability & Performance");
        TopicProgress caching = design.topics().getFirst();
        assertThat(caching.questions()).isEqualTo(2);
        assertThat(caching.averageScore()).isEqualTo(5.5);
        assertThat(design.topics().get(1).questions()).isEqualTo(1);
    }

    @Test
    void codingCountsUnderTheMainConceptsTopicWithOrWithoutFocusTopics()
    {
        // A focus-topic round stored "Graphs", a free round the concept label; both land in Graphs.
        assertThat(QuestionTopics.categories(RoundType.CODING, facts("Graphs", Concept.TOPOLOGICAL_SORT, null)))
                .containsExactly("Graphs");
        assertThat(QuestionTopics.categories(RoundType.CODING, facts("Topological sort", Concept.TOPOLOGICAL_SORT, null)))
                .containsExactly("Graphs");
        // Older rows without a catalog problem: a stored concept label still maps, anything else stays.
        assertThat(QuestionTopics.categories(RoundType.CODING, facts("Graphs: BFS", null, null)))
                .containsExactly("Graphs");
        assertThat(QuestionTopics.categories(RoundType.CODING, facts("Heaps", null, null)))
                .containsExactly("Heaps & Priority Queues");
        assertThat(QuestionTopics.categories(RoundType.CODING, facts("Matrix rotation", null, null)))
                .containsExactly("Matrix rotation");
        assertThat(QuestionTopics.categories(RoundType.CODING, facts(null, null, null))).isEmpty();
    }

    @Test
    void standardUsesPlannedCategoriesElseAFocusOrCatalogTopicElseOther()
    {
        assertThat(QuestionTopics.categories(RoundType.STANDARD, new QuestionFacts("Kafka consumer lag",
                List.of("Apache Kafka", "Delivery Guarantees & Idempotency"), null, null, List.of())))
                .containsExactly("Apache Kafka", "Delivery Guarantees & Idempotency");
        // Older questions, planned before categories: a catalog or focus topic stays, a free label is Other.
        assertThat(QuestionTopics.categories(RoundType.STANDARD,
                new QuestionFacts("spring boot", List.of(), null, null, List.of())))
                .containsExactly("spring boot");
        assertThat(QuestionTopics.categories(RoundType.STANDARD,
                new QuestionFacts("Our billing platform", List.of(), null, null, List.of("Our Billing Platform"))))
                .containsExactly("Our billing platform");
        assertThat(QuestionTopics.categories(RoundType.STANDARD,
                new QuestionFacts("System design: rate limiter", List.of(), null, null, List.of())))
                .isEmpty();
    }

    @Test
    void systemDesignCountsUnderTheProblemsTagsExceptTheSharedOne()
    {
        assertThat(QuestionTopics.categories(RoundType.SYSTEM_DESIGN, facts("Caching", null,
                List.of("High-Level System Design", "Caching", "Distributed Systems"))))
                .containsExactly("Caching", "Distributed Systems");
        assertThat(QuestionTopics.categories(RoundType.SYSTEM_DESIGN, facts("High-Level System Design", null, null)))
                .containsExactly("High-Level System Design");
        assertThat(QuestionTopics.categories(RoundType.STANDARD, facts("Spring Boot", null, null)))
                .containsExactly("Spring Boot");
    }

    private static QuestionFacts facts(String topic, Concept mainConcept, List<String> designTopics)
    {
        return new QuestionFacts(topic, List.of(), mainConcept, designTopics, List.of());
    }

    private static RoundProgress round(ProgressDashboard dashboard, RoundType type)
    {
        return dashboard.rounds().stream().filter(r -> r.roundType() == type).findFirst().orElseThrow();
    }
}
