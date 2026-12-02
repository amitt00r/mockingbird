package com.mockinterviewer.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.DesignReview;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.progress.ProgressCalculator.QuestionFacts;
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
                new ScoredInterview(1L, 1, "Acme", RoundType.CODING, 60, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Dynamic Programming"), "Coin Change", false, 6),
                        new ScoredQuestion(List.of("Graphs"), "Number of Islands", true, 0))),
                new ScoredInterview(2L, 2, "Acme", RoundType.CODING, 85, DAY2, null, List.of(
                        new ScoredQuestion(List.of("dynamic programming"), "Edit Distance", false, 9),
                        new ScoredQuestion(List.of(), "Untitled", false, 7))),
                new ScoredInterview(3L, 1, "Globex", RoundType.STANDARD, 40, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Spring Boot"), "What does auto-configuration do?", false, 4)))));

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
        assertThat(dp.history()).extracting(ProgressDtos.QuestionScore::title).containsExactly("Edit Distance", "Coin Change");

        TopicProgress graphs = coding.topics().get(1);
        assertThat(graphs.skipped()).isEqualTo(1);
        assertThat(graphs.answered()).isZero();
        assertThat(graphs.averageScore()).isEqualTo(0.0);

        assertThat(round(dashboard, RoundType.STANDARD).topics()).singleElement()
                .extracting(TopicProgress::averageScore).isEqualTo(4.0);
        assertThat(round(dashboard, RoundType.STANDARD).phases()).isEmpty();
    }

    @Test
    void averagesDesignPhasesOverInterviewsThatReachedThem()
    {
        DesignReview first = new DesignReview(List.of(new DesignReview.PhaseReview(DesignPhase.SCOPE, 8, ""),
                new DesignReview.PhaseReview(DesignPhase.DEEP_DIVE, null, "")), List.of());
        DesignReview second = new DesignReview(List.of(new DesignReview.PhaseReview(DesignPhase.SCOPE, 5, ""),
                new DesignReview.PhaseReview(DesignPhase.DEEP_DIVE, 6, "")), List.of());

        RoundProgress design = round(ProgressCalculator.build(List.of(
                new ScoredInterview(1L, 1, "Acme", RoundType.SYSTEM_DESIGN, 70, DAY1, first,
                        List.of(new ScoredQuestion(List.of("High-Level System Design"), "URL Shortener", false, 7))),
                new ScoredInterview(2L, 1, "Acme", RoundType.SYSTEM_DESIGN, 50, DAY2, second,
                        List.of(new ScoredQuestion(List.of("High-Level System Design"), "Chat App", false, 5))))),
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
                new ScoredInterview(1L, 1, "Acme", RoundType.SYSTEM_DESIGN, 70, DAY1, null, List.of(
                        new ScoredQuestion(List.of("Caching", "Scalability & Performance", "caching"),
                                "URL Shortener", false, 7))),
                new ScoredInterview(2L, 1, "Acme", RoundType.SYSTEM_DESIGN, 40, DAY2, null, List.of(
                        new ScoredQuestion(List.of("Caching"), "News Feed", false, 4))))),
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
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts("Graphs", Concept.TOPOLOGICAL_SORT, null)))
                .containsExactly("Graphs");
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts("Topological sort", Concept.TOPOLOGICAL_SORT, null)))
                .containsExactly("Graphs");
        // Older rows without a catalog problem: a stored concept label still maps, anything else stays.
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts("Graphs: BFS", null, null)))
                .containsExactly("Graphs");
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts("Heaps", null, null)))
                .containsExactly("Heaps & Priority Queues");
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts("Matrix rotation", null, null)))
                .containsExactly("Matrix rotation");
        assertThat(ProgressCalculator.categories(RoundType.CODING, facts(null, null, null))).isEmpty();
    }

    @Test
    void standardUsesPlannedCategoriesElseAFocusOrCatalogTopicElseOther()
    {
        assertThat(ProgressCalculator.categories(RoundType.STANDARD, new QuestionFacts("Kafka consumer lag",
                List.of("Apache Kafka", "Delivery Guarantees & Idempotency"), null, null, List.of())))
                .containsExactly("Apache Kafka", "Delivery Guarantees & Idempotency");
        // Older questions, planned before categories: a catalog or focus topic stays, a free label is Other.
        assertThat(ProgressCalculator.categories(RoundType.STANDARD,
                new QuestionFacts("spring boot", List.of(), null, null, List.of())))
                .containsExactly("spring boot");
        assertThat(ProgressCalculator.categories(RoundType.STANDARD,
                new QuestionFacts("Our billing platform", List.of(), null, null, List.of("Our Billing Platform"))))
                .containsExactly("Our billing platform");
        assertThat(ProgressCalculator.categories(RoundType.STANDARD,
                new QuestionFacts("System design: rate limiter", List.of(), null, null, List.of())))
                .isEmpty();
    }

    @Test
    void systemDesignCountsUnderTheProblemsTagsExceptTheSharedOne()
    {
        assertThat(ProgressCalculator.categories(RoundType.SYSTEM_DESIGN, facts("Caching", null,
                List.of("High-Level System Design", "Caching", "Distributed Systems"))))
                .containsExactly("Caching", "Distributed Systems");
        assertThat(ProgressCalculator.categories(RoundType.SYSTEM_DESIGN, facts("High-Level System Design", null, null)))
                .containsExactly("High-Level System Design");
        assertThat(ProgressCalculator.categories(RoundType.STANDARD, facts("Spring Boot", null, null)))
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
