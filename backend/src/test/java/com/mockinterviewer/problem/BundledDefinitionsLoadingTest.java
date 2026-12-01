package com.mockinterviewer.problem;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.problem.ProblemService.CatalogItem;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Startup stores bundled write-ups for catalog problems without one, and skips files naming no problem. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bundleddefinitions;DB_CLOSE_DELAY=-1",
        "app.problems.definitions=classpath*:problems/bundled-test/*.json"})
@RequiredArgsConstructor
class BundledDefinitionsLoadingTest
{

    private final ProblemService problems;

    @MockitoBean InterviewAi ai;

    @Test
    void startupStoresBundledWriteUpsForProblemsWithoutOne()
    {
        Map<String, CatalogItem> bySlug = problems.catalogItems(null).stream()
                .collect(Collectors.toMap(CatalogItem::slug, i -> i));

        assertThat(bySlug.get("gamma-heaps").written()).isTrue();
        assertThat(problems.statement(bySlug.get("gamma-heaps").id())).get()
                .satisfies(p -> assertThat(p.referenceSolution()).as("candidate view").isNull());
        assertThat(bySlug.get("alpha-trees").written()).isFalse();
    }
}
