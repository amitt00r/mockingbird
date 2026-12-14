package com.mockinterviewer.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.assistant.FlowchartDrawing.Flowchart;
import com.mockinterviewer.assistant.WhiteboardDrawing.Invalid;
import com.mockinterviewer.assistant.WhiteboardDrawing.Valid;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FlowchartDrawingTest
{

    private final FlowchartDrawing tool = new FlowchartDrawing(new ObjectMapper());

    static Map<String, Object> node(String id, String label, String shape)
    {
        return Map.of("id", id, "label", label, "shape", shape);
    }

    static Map<String, Object> edge(String from, String to, String label)
    {
        return Map.of("from", from, "to", to, "label", label);
    }

    /** A cache lookup with a decision and both paths ending. */
    static Map<String, Object> cacheLookup()
    {
        return Map.of("title", "Cache lookup", "steps", List.of(
                Map.of("say", "A request comes in and we check the cache.", "nodes", List.of(
                        node("start", "Start", "terminal"), node("hit", "Key in cache?", "decision")),
                        "edges", List.of(Map.of("from", "start", "to", "hit"))),
                Map.of("say", "On a hit we return it, else we read the database.", "nodes", List.of(
                        node("ret", "Return value", "io"), node("db", "Read from DB", "data"),
                        node("end", "End", "terminal")), "edges", List.of(
                        edge("hit", "ret", "Yes"), edge("hit", "db", "No"), edge("db", "ret", ""),
                        Map.of("from", "ret", "to", "end")))));
    }

    @Test
    void readsAValidFlowchart()
    {
        var parsed = tool.parse(cacheLookup());
        assertThat(parsed).isInstanceOf(Valid.class);
        Flowchart f = ((Valid<Flowchart>) parsed).drawing();
        assertThat(f.steps().get(1).nodes()).extracting(FlowchartDrawing.FlowNode::shape)
                .containsExactly("io", "data", "terminal");
        assertThat(f.steps().get(1).edges().get(1).label()).isEqualTo("No");
        assertThat(f.type()).isEqualTo("flowchart");
    }

    @Test
    void reportsWhatIsWrong()
    {
        var parsed = tool.parse(Map.of("title", "x", "direction", "up", "steps", List.of(
                Map.of("say", "Go.", "nodes", List.of(node("a", "A", "hexagon"), node("a", "Again", "process")),
                        "edges", List.of(edge("a", "b", "Yes"), edge("a", "a", "loop"),
                                edge("a", "a", "a label far too long for an arrow"))))));
        assertThat(((Invalid<Flowchart>) parsed).message()).contains("direction must be one of", "shape 'hexagon'",
                "'a' is used twice", "a -> b names a node not drawn yet", "from 'a' to itself", "longer than 24");
    }
}
