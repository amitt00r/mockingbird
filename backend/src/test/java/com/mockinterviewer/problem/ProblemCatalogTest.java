package com.mockinterviewer.problem;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.problem.ProblemService.CatalogEntry;
import com.mockinterviewer.topic.TopicCatalog;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The real catalog file, checked as data: extending it must keep it complete and consistent. */
class ProblemCatalogTest
{

    private static final Set<String> COMPANIES = Set.of("google", "amazon", "meta", "microsoft", "apple", "bloomberg",
            "uber", "linkedin", "adobe", "airbnb", "goldman-sachs", "salesforce", "databricks", "doordash", "lyft");

    @Test
    void everyConceptHasEnoughProblemsAndTheEntriesAreConsistent() throws Exception
    {
        List<CatalogEntry> entries;
        try (InputStream in = getClass().getResourceAsStream("/problems/catalog.json"))
        {
            entries = ProblemService.parseCatalog(in, new ObjectMapper());
        }

        assertThat(entries).hasSizeGreaterThanOrEqualTo(300);
        assertThat(entries.stream().map(e -> ProblemService.tagKey(e.title())).collect(Collectors.toSet()))
                .as("titles are unique").hasSize(entries.size());
        assertThat(entries).allSatisfy(e ->
        {
            assertThat(e.slug()).matches("[a-z0-9]+(-[a-z0-9]+)*");
            assertThat(e.concepts()).doesNotHaveDuplicates();
            assertThat(e.companies()).isNotEmpty().isSubsetOf(COMPANIES);
            if (e.kind() == ProblemKind.DESIGN)
            {
                assertThat(e.concepts()).as(e.slug()).contains(Concept.DESIGN);
            }
        });
        // Every concept can fill a medium slot and has room to avoid repeats.
        Map<Concept, Map<Difficulty, Integer>> coverage = ProblemService.coverage(entries);
        for (Concept c : Concept.values())
        {
            Map<Difficulty, Integer> byDifficulty = coverage.getOrDefault(c, Map.of());
            assertThat(byDifficulty.values().stream().mapToInt(Integer::intValue).sum()).as(c + " problems")
                    .isGreaterThanOrEqualTo(6);
            assertThat(byDifficulty.getOrDefault(Difficulty.MEDIUM, 0)).as(c + " medium problems")
                    .isGreaterThanOrEqualTo(3);
        }
    }

    @Test
    void everyDsaFocusTopicMapsToConcepts()
    {
        List<String> dsa = TopicCatalog.CATEGORIES.stream().filter(c -> c.name().equals("Data Structures & Algorithms"))
                .findFirst().orElseThrow().topics();
        for (String topic : dsa)
        {
            boolean general = topic.equals("Data Structures & Algorithms") || topic.equals("Complexity Analysis");
            assertThat(Concept.forTopic(topic)).as(topic).matches(s -> general == s.isEmpty());
        }
        assertThat(Concept.forTopic("Union Find")).containsExactly(Concept.UNION_FIND);
        assertThat(Concept.forTopic("DP")).containsExactlyInAnyOrder(Concept.DP_1D, Concept.DP_2D);
        assertThat(Concept.forTopic("Kubernetes")).isEmpty();
    }

    @Test
    void everyConceptBelongsToADsaTopicThatCoversIt()
    {
        List<String> dsa = TopicCatalog.CATEGORIES.stream().filter(c -> c.name().equals("Data Structures & Algorithms"))
                .findFirst().orElseThrow().topics();
        for (Concept c : Concept.values())
        {
            assertThat(dsa).as(c + " topic").contains(c.topic());
            assertThat(Concept.forTopic(c.topic())).as(c + " topic covers it").contains(c);
        }
        assertThat(Concept.byLabel("graphs: bfs")).contains(Concept.GRAPH_BFS);
        assertThat(Concept.byLabel("Kubernetes")).isEmpty();
    }

    @Test
    void companyNamesMatchTheirTags()
    {
        Problem p = new Problem("x");
        p.update("X", Difficulty.MEDIUM, ProblemKind.FUNCTION, Concept.ARRAY, Set.of(Concept.ARRAY),
                Set.of("google", "goldmansachs", "meta", "amazon"));
        List<Problem> catalog = List.of(p);
        assertThat(ProblemService.companyTags("Google", catalog)).containsExactly("google");
        assertThat(ProblemService.companyTags("Goldman Sachs", catalog)).containsExactly("goldmansachs");
        assertThat(ProblemService.companyTags("Facebook", catalog)).containsExactly("meta");
        assertThat(ProblemService.companyTags("Amazon Web Services", catalog)).containsExactly("amazon");
        assertThat(ProblemService.companyTags("Acme", catalog)).isEmpty();
    }
}
