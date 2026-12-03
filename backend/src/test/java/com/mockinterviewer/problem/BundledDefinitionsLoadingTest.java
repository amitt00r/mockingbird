package com.mockinterviewer.problem;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.problem.ProblemService.CatalogItem;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Startup stores bundled write-ups for catalog problems without one, skips files naming no problem, and re-syncs a
 * stored write-up that didn't come from the file as it is now.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bundleddefinitions;DB_CLOSE_DELAY=-1",
        "app.problems.definitions=classpath*:problems/bundled-test/*.json"})
@RequiredArgsConstructor
class BundledDefinitionsLoadingTest
{

    private final ProblemService problems;
    private final ProblemDefinitionRepository definitions;
    private final ObjectMapper json;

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

    @Test
    void resyncReplacesAWriteUpThatDidNotComeFromTheFileAsItIsNow()
    {
        Long id = problems.catalogItems(null).stream().filter(i -> i.slug().equals("gamma-heaps")).findFirst()
                .orElseThrow().id();
        ProblemDefinition stored = definitions.findById(id).orElseThrow();
        CodingProblem fromFile = stored.getDefinition();
        String fileHash = stored.getBundledHash();
        assertThat(fileHash).hasSize(64);
        assertThat(problems.syncBundledDefinitions()).as("unchanged file").isEqualTo(new ProblemService.BundledSync(0, 0));

        // An older copy: the file has changed since, or the AI wrote it.
        ObjectNode older = json.valueToTree(fromFile);
        older.put("statement", "An older statement.");
        stored.resync(json.convertValue(older, CodingProblem.class), "older");
        definitions.save(stored);

        assertThat(problems.syncBundledDefinitions()).isEqualTo(new ProblemService.BundledSync(0, 1));
        ProblemDefinition resynced = definitions.findById(id).orElseThrow();
        assertThat(resynced.getDefinition().statement()).isEqualTo(fromFile.statement());
        assertThat(resynced.getBundledHash()).isEqualTo(fileHash);
        assertThat(resynced.isVerified()).isFalse();
    }
}
