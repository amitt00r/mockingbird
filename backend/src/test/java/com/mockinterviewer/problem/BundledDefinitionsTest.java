package com.mockinterviewer.problem;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.DiagramKind;
import com.mockinterviewer.ai.AiOutputs.ProblemExample;
import com.mockinterviewer.ai.AiOutputs.ProblemLanguage;
import com.mockinterviewer.ai.AiOutputs.ProblemTest;
import com.mockinterviewer.code.CodeChecker;
import com.mockinterviewer.code.CodeRunner;
import com.mockinterviewer.code.CodeRunner.Verification;
import com.mockinterviewer.code.CodeRunner.VerifyStatus;
import com.mockinterviewer.code.CodeRunnerProperties;
import com.mockinterviewer.code.CodeSandbox;
import com.mockinterviewer.problem.ProblemService.CatalogEntry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The write-ups shipped in {@code problems/definitions/<slug>.json}, checked as data: each names a catalog problem,
 * has every field a planned problem needs, and its tests are laid out as the app expects (one visible test per
 * example, first, then hidden ones). Running the reference solution over every test is slower, so it is opt-in:
 * {@code -Dverify-definitions=all}, or a comma-separated list of slugs for a new batch. A file only passes the run
 * when the reference agrees with every test, visible and hidden, so nothing is corrected silently at startup.
 */
class BundledDefinitionsTest
{

    public static final Path FOLDER = Path.of("src/main/resources/problems/definitions");
    public static final String VERIFY_PROPERTY = "verify-definitions";

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);

    @TestFactory
    Stream<DynamicTest> everyBundledWriteUpIsComplete() throws IOException
    {
        Map<String, CatalogEntry> catalog = catalog();
        return files().map(file -> DynamicTest.dynamicTest(slug(file), () ->
        {
            CatalogEntry entry = catalog.get(slug(file));
            assertThat(entry).as("catalog problem for " + file.getFileName()).isNotNull();
            CodingProblem p = JSON.readValue(file.toFile(), CodingProblem.class);
            assertThat(p.title()).isEqualTo(entry.title());
            assertThat(p.language()).isEqualTo(ProblemLanguage.JAVA);
            assertThat(List.of(p.topic(), p.spokenPrompt(), p.statement(), p.referenceSolution()))
                    .allSatisfy(s -> assertThat(s).isNotBlank());
            assertThat(p.examples()).hasSizeBetween(2, 3);
            assertThat(p.constraints()).isNotEmpty();
            assertThat(p.compare()).isNotNull();
            assertThat(p.hasTests()).isTrue();
            assertThat(p.signature().className()).isNotBlank();
            List<ProblemTest> visible = p.tests().stream().filter(t -> !t.hidden()).toList();
            assertThat(visible).as("one visible test per example").hasSize(p.examples().size());
            assertThat(p.tests().subList(0, visible.size())).as("visible tests come first").containsExactlyElementsOf(visible);
            assertThat(p.tests().size() - visible.size()).as("hidden tests").isGreaterThanOrEqualTo(6);
            for (ProblemTest t : p.tests())
            {
                JsonNode input = JSON.readTree(t.input());
                assertThat(input.isArray()).as("input is a JSON array: " + t.input()).isTrue();
                JSON.readTree(t.expected());
            }
            for (ProblemExample e : p.examples())
            {
                if (e.diagram() != null && e.diagram().kind() != DiagramKind.NONE)
                {
                    assertThat(drawable(e.diagram().kind(), JSON.readTree(e.diagram().data())))
                            .as("diagram of " + e.input() + ": " + e.diagram().data()).isTrue();
                }
            }
        }));
    }

    /** Whether a diagram's data has the shape its kind needs (see `AiOutputs.Diagram`), panels included. */
    private static boolean drawable(DiagramKind kind, JsonNode data)
    {
        if (data.has("panels"))
        {
            boolean any = false;
            for (JsonNode panel : data.get("panels"))
            {
                DiagramKind own = panel.has("kind") ? DiagramKind.valueOf(panel.get("kind").asText()) : kind;
                if (!drawable(own, panel))
                {
                    return false;
                }
                any = true;
            }
            return any;
        }
        return switch (kind)
        {
            case NONE -> false;
            case BINARY_TREE, ARRAY, BARS -> data.isArray() || data.path("values").isArray();
            case LINKED_LIST -> data.path("values").isArray();
            case GRID -> data.path("cells").isArray() && data.get("cells").get(0).isArray();
            case GRAPH -> data.path("nodes").isArray() && data.path("edges").isArray();
            case INTERVALS -> data.path("intervals").isArray() || data.path("rows").isArray();
            case POINTS -> data.path("points").isArray();
            case TRIANGLE -> data.path("rows").isArray();
            case NARY_TREE -> data.path("root").isObject();
        };
    }

    @TestFactory
    Stream<DynamicTest> referenceSolutionsPassEveryTest() throws IOException
    {
        String wanted = System.getProperty(VERIFY_PROPERTY, "").strip();
        if (wanted.isEmpty())
        {
            return Stream.empty();
        }
        Set<String> slugs = wanted.equals("all") ? null
                : Arrays.stream(wanted.split(",")).map(String::strip).collect(Collectors.toSet());
        CodeSandbox sandbox = new CodeSandbox(new CodeRunnerProperties(CodeRunnerProperties.Mode.LOCAL, null, null,
                null, null, 30, null, "./target/code-runs"));
        CodeRunner runner = new CodeRunner(sandbox, new CodeChecker(sandbox));
        return files().filter(f -> slugs == null || slugs.contains(slug(f))).map(file ->
                DynamicTest.dynamicTest(slug(file), () ->
                {
                    CodingProblem p = JSON.readValue(file.toFile(), CodingProblem.class);
                    Verification v = runner.verification(p);
                    assertThat(v.status()).as("the reference compiles, runs and agrees with the examples")
                            .isEqualTo(VerifyStatus.VERIFIED);
                    assertThat(v.problem().tests()).as("the reference agrees with every hidden test")
                            .containsExactlyElementsOf(p.tests());
                }));
    }

    private static Map<String, CatalogEntry> catalog() throws IOException
    {
        try (InputStream in = BundledDefinitionsTest.class.getResourceAsStream("/problems/catalog.json"))
        {
            return ProblemService.parseCatalog(in, new ObjectMapper()).stream()
                    .collect(Collectors.toMap(CatalogEntry::slug, Function.identity()));
        }
    }

    private static Stream<Path> files() throws IOException
    {
        if (!Files.isDirectory(FOLDER))
        {
            return Stream.empty();
        }
        try (Stream<Path> listed = Files.list(FOLDER))
        {
            return listed.filter(f -> f.toString().endsWith(".json")).sorted().toList().stream();
        }
    }

    private static String slug(Path file)
    {
        return file.getFileName().toString().replaceFirst("\\.json$", "");
    }
}
