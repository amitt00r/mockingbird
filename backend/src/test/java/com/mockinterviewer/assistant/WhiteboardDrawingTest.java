package com.mockinterviewer.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.assistant.WhiteboardDrawing.Drawing;
import com.mockinterviewer.assistant.WhiteboardDrawing.Invalid;
import com.mockinterviewer.assistant.WhiteboardDrawing.Valid;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WhiteboardDrawingTest
{

    private final WhiteboardDrawing drawing = new WhiteboardDrawing(new ObjectMapper());

    static Map<String, Object> step(String say, List<Map<String, Object>> nodes, List<Map<String, Object>> edges)
    {
        return Map.of("say", say, "nodes", nodes, "edges", edges);
    }

    static Map<String, Object> node(String id, String label, int col, int row)
    {
        return Map.of("id", id, "label", label, "component", "Service", "col", col, "row", row);
    }

    @Test
    void readsAValidDrawing()
    {
        var parsed = drawing.parse(Map.of("title", "URL shortener", "steps", List.of(
                step("Users call the API.", List.of(node("users", "Users", 0, 0), node("api", "URL service", 2, 0)),
                        List.of(Map.of("from", "users", "to", "api"))),
                // an arrow may join nodes of earlier steps
                step("It reads the cache.", List.of(node("cache", "Cache", 2, 1)),
                        List.of(Map.of("from", "api", "to", "cache", "dashed", true, "seq", 2))))));
        assertThat(parsed).isInstanceOf(Valid.class);
        Drawing d = ((Valid<Drawing>) parsed).drawing();
        assertThat(d.steps()).hasSize(2);
        assertThat(d.steps().get(0).nodes().get(1).component()).isEqualTo("Service");
        assertThat(d.steps().get(1).edges().get(0).dashed()).isTrue();
        assertThat(d.steps().get(1).edges().get(0).seq()).isEqualTo(2);
    }

    @Test
    void joinsOnlyItsOwnNodes()
    {
        var parsed = drawing.parse(Map.of("title", "x", "steps", List.of(
                step("The API reads the database.", List.of(node("api", "API", 0, 0)),
                        List.of(Map.of("from", "api", "to", "db"))),
                Map.of("say", "Grouped.", "groups", List.of(Map.of("label", "Tier", "nodes", List.of("api", "db")))))));
        assertThat(((Invalid<Drawing>) parsed).message()).contains("names 'db', which is not a node of this drawing",
                "group 'Tier' names nodes not drawn yet");
    }

    @Test
    void listsEveryProblemForTheModel()
    {
        var parsed = drawing.parse(Map.of("title", "x", "steps", List.of(
                step("", List.of(node("a", "A", 0, 0), node("a", "x".repeat(41), 13, 0)), List.of(Map.of("from", "a"))))));
        assertThat(parsed).isInstanceOf(Invalid.class);
        assertThat(((Invalid<Drawing>) parsed).message())
                .contains("step 1 needs 'say'", "node id 'a' is used twice", "1-40 characters",
                        "col and row between 0 and 12", "arrow without 'from' and 'to'");
        assertThat(drawing.parse(Map.of("title", "x", "steps", List.of()))).isInstanceOf(Invalid.class);
    }

    @Test
    void describesTheComponentsItCanDraw()
    {
        var tool = drawing.tool();
        assertThat(tool.name()).isEqualTo("draw_on_whiteboard");
        assertThat(tool.description()).contains("Load Balancer", "Relational DB", "Apache Kafka");
    }

    /** The names offered to Nikolai are exactly the icons the frontend can draw (its coreIcons.ts) plus the shapes. */
    @Test
    void offersExactlyTheIconsTheBoardHas() throws IOException
    {
        String source = Files.readString(Path.of("../frontend/src/components/coreIcons.ts"));
        List<String> icons = Pattern.compile("\\['([^']+)', '[^']+'\\]").matcher(source).results()
                .map(m -> m.group(1)).toList();
        List<String> offered = WhiteboardDrawing.COMPONENTS.lines()
                .flatMap(line -> Arrays.stream(line.substring(line.indexOf(": ") + 2).split(", "))).toList();
        assertThat(icons).isNotEmpty();
        assertThat(offered).containsExactlyInAnyOrderElementsOf(
                Stream.concat(Stream.of("Box", "Note", "Decision"), icons.stream()).toList());
    }

    @Test
    void appendsASecondDrawingAsMoreSteps()
    {
        Drawing first = new Drawing("A", List.of(new WhiteboardDrawing.Step("one", null, null, null)));
        Drawing next = new Drawing("B", List.of(new WhiteboardDrawing.Step("two", null, null, null)));
        assertThat(WhiteboardDrawing.append(first, next).steps()).extracting(WhiteboardDrawing.Step::say)
                .containsExactly("one", "two");
        assertThat(WhiteboardDrawing.append(null, next)).isSameAs(next);
    }

    @Test
    void aRedrawReplacesAnEarlierDrawingInTheSameReply()
    {
        Drawing first = new Drawing("A", List.of(new WhiteboardDrawing.Step("one", null, null, null)));
        Drawing redraw = new Drawing("B", List.of(new WhiteboardDrawing.Step("two", null, null, null)), true);
        assertThat(WhiteboardDrawing.append(first, redraw)).isSameAs(redraw);
        assertThat(WhiteboardDrawing.append(redraw, first).clears()).isTrue();
    }

    @Test
    void readsTheClearFlag()
    {
        var parsed = drawing.parse(Map.of("title", "A", "clear", true, "steps", List.of(Map.of("say", "one"))));
        assertThat(((Valid<Drawing>) parsed).drawing().clears()).isTrue();
    }
}
