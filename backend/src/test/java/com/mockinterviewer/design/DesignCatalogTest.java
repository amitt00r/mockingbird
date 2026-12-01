package com.mockinterviewer.design;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.topic.TopicCatalog;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Checks the real catalog file: every problem complete, topics from the topic catalog, enough of each. */
class DesignCatalogTest
{

    private final List<DesignProblem> problems = DesignCatalog.load(DesignCatalog.RESOURCE);

    @Test
    void hasEnoughDistinctProblems()
    {
        assertThat(problems).hasSizeGreaterThanOrEqualTo(40);
        assertThat(problems).extracting(DesignProblem::slug).doesNotHaveDuplicates()
                .allMatch(s -> s.matches("[a-z0-9]+(-[a-z0-9]+)*"));
        assertThat(problems).extracting(DesignProblem::title).doesNotHaveDuplicates();
    }

    @Test
    void everyBriefIsComplete()
    {
        assertThat(problems).allSatisfy(p ->
        {
            assertThat(p.title()).isNotBlank();
            assertThat(p.prompt()).as(p.slug()).isNotBlank().endsWith(".");
            assertThat(p.functional()).as(p.slug()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(p.outOfScope()).as(p.slug()).isNotEmpty();
            assertThat(p.scale()).as(p.slug()).isNotEmpty();
            assertThat(p.nonFunctional()).as(p.slug()).isNotEmpty();
            assertThat(p.components()).as(p.slug()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(p.deepDives()).as(p.slug()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(p.pitfalls()).as(p.slug()).isNotEmpty();
            assertThat(p.companies()).as(p.slug()).isNotEmpty().allMatch(c -> c.matches("[a-z0-9]+"));
        });
    }

    @Test
    void topicsComeFromTheTopicCatalog()
    {
        Set<String> known = TopicCatalog.CATEGORIES.stream().flatMap(c -> c.topics().stream())
                .collect(Collectors.toSet());
        assertThat(problems).allSatisfy(p ->
        {
            assertThat(p.topics()).as(p.slug()).contains("High-Level System Design");
            assertThat(p.topics()).as(p.slug()).isSubsetOf(known);
        });
    }

    @Test
    void theMainSystemDesignTopicsEachHaveSeveralProblems()
    {
        Map<String, Integer> count = new HashMap<>();
        problems.forEach(p -> p.topics().forEach(t -> count.merge(t, 1, Integer::sum)));
        for (String topic : List.of("Scalability & Performance", "Caching", "Distributed Systems",
                "Consistency & CAP", "Resilience & Fault Tolerance", "Rate Limiting & Load Balancing",
                "Event-Driven Architecture", "Microservices Architecture", "API Design"))
        {
            assertThat(count.getOrDefault(topic, 0)).as(topic).isGreaterThanOrEqualTo(3);
        }
    }

    @Test
    void theBriefIsHiddenFromTheCandidate()
    {
        DesignProblem p = problems.getFirst().forCandidate();
        assertThat(p.title()).isNotBlank();
        assertThat(p.scale()).isEmpty();
        assertThat(p.deepDives()).isEmpty();
        assertThat(p.pitfalls()).isEmpty();
    }
}
