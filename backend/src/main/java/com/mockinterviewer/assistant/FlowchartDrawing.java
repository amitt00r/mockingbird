package com.mockinterviewer.assistant;

import static com.mockinterviewer.assistant.WhiteboardDrawing.array;
import static com.mockinterviewer.assistant.WhiteboardDrawing.bool;
import static com.mockinterviewer.assistant.WhiteboardDrawing.list;
import static com.mockinterviewer.assistant.WhiteboardDrawing.object;
import static com.mockinterviewer.assistant.WhiteboardDrawing.props;
import static com.mockinterviewer.assistant.WhiteboardDrawing.str;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.chat.ChatTool;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Nikolai's {@code draw_flowchart} tool: a flowchart (an algorithm, a decision process, a request's handling) he draws
 * on the whiteboard page while explaining it, in steps. Nodes have the standard flowchart shapes (terminal, process,
 * decision, input/output, subprocess, data store) and the browser lays them out by itself
 * ({@code src/nikolaiFlowchart.ts}: ranks down the page, a decision's second branch to the side, loops round the
 * side), so the model gives no positions. Like {@link WhiteboardDrawing}, only Nikolai has it, and {@code clear}
 * erases his earlier drawings first.
 */
@Component
@RequiredArgsConstructor
public class FlowchartDrawing
{

    public static final String NAME = "draw_flowchart";
    public static final int MAX_STEPS = 10;
    public static final int MAX_NODES = 30;
    public static final int MAX_EDGES = 45;
    public static final int MAX_LABEL_CHARS = 60;
    public static final int MAX_EDGE_LABEL_CHARS = 24;
    public static final List<String> SHAPES = List.of("terminal", "process", "decision", "io", "subprocess", "data");
    public static final List<String> DIRECTIONS = List.of("down", "right");

    private final ObjectMapper json;

    /** A whole flowchart: its steps in the order they appear; {@code direction} null = down. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Flowchart(String title, String direction, List<FlowStep> steps, Boolean clear) implements BoardDrawing
    {
        @JsonProperty("type")
        public String type()
        {
            return "flowchart";
        }

        @Override
        public boolean clears()
        {
            return Boolean.TRUE.equals(clear);
        }

        @Override
        public int stepCount()
        {
            return steps.size();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FlowStep(String say, List<FlowNode> nodes, List<FlowEdge> edges)
    {
    }

    /** A node; {@code shape} null = process. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FlowNode(String id, String label, String shape)
    {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FlowEdge(String from, String to, String label)
    {
    }

    /** The tool as the chat model sees it. */
    public ChatTool tool()
    {
        Map<String, Object> node = object(props(
                "id", str("Short id, unique in this flowchart, e.g. 'check'."),
                "label", str("The node's text, at most " + MAX_LABEL_CHARS + " characters: an action ('Hash the "
                        + "URL'), or for a decision a short question ('Key in cache?')."),
                "shape", Map.of("type", "string", "enum", SHAPES, "description", "terminal (Start / End, an "
                        + "oval), process (an action, a box; the default), decision (a yes/no or multi-way question, "
                        + "a diamond), io (input or output, e.g. 'Read request', 'Return 404', a parallelogram), "
                        + "subprocess (a step detailed elsewhere), data (a database or store read or written).")),
                List.of("id", "label"));
        Map<String, Object> edge = object(props(
                "from", str("Node id the arrow starts at."),
                "to", str("Node id it points to; pointing back to an earlier node makes a loop."),
                "label", str("Optional, at most " + MAX_EDGE_LABEL_CHARS + " characters: label every arrow out of "
                        + "a decision ('Yes' / 'No', 'hit' / 'miss').")),
                List.of("from", "to"));
        Map<String, Object> step = object(props(
                "say", str("What you say aloud while this step appears: one or two plain spoken sentences "
                        + "explaining it, no markdown."),
                "nodes", array(node, "Nodes this step adds."),
                "edges", array(edge, "Arrows this step adds, between nodes of this step or earlier ones.")),
                List.of("say"));
        Map<String, Object> schema = object(props(
                "title", str("A short title written above the flowchart, e.g. 'Rate limiter check'."),
                "direction", Map.of("type", "string", "enum", DIRECTIONS, "description", "Which way the main flow "
                        + "runs: down (the default) or right (for short, wide processes)."),
                "steps", array(step, "1-" + MAX_STEPS + " steps, in order."),
                "clear", bool("True to erase your earlier drawings first (the user's own shapes stay). Use it "
                        + "whenever you change a flowchart you drew: redraw it whole, with the changes.")),
                List.of("title", "steps"));
        String description = "Draw a flowchart on the whiteboard while you explain it: standard shapes (oval Start "
                + "and End, process boxes, decision diamonds, input/output parallelograms) joined by arrows, laid "
                + "out by the app (the main path straight down, a decision's first arrow continues it and its other "
                + "arrows go to the side; arrows back to earlier nodes become loops). The app opens its whiteboard "
                + "page and adds each step as you say its 'say' text. Use it for an algorithm's logic, a decision "
                + "process, retry or error handling, a request's handling inside one service, or whenever the user "
                + "asks for a flowchart; use draw_on_whiteboard for an architecture and draw_sequence_diagram for "
                + "messages between components over time. Start with a terminal node, end every path at a terminal "
                + "node, list a decision's main (usually Yes) arrow first, and keep labels short. Without 'clear' "
                + "it goes beside what is already on the board.";
        return new ChatTool(NAME, description, schema);
    }

    public WhiteboardDrawing.Parsed<Flowchart> parse(Map<String, Object> arguments)
    {
        Flowchart flowchart;
        try
        {
            flowchart = json.convertValue(arguments, Flowchart.class);
        }
        catch (IllegalArgumentException e)
        {
            return new WhiteboardDrawing.Invalid<>("The flowchart could not be read: " + e.getMessage());
        }
        List<String> problems = validate(flowchart);
        return problems.isEmpty() ? new WhiteboardDrawing.Valid<>(flowchart)
                : new WhiteboardDrawing.Invalid<>("Fix the flowchart and call " + NAME + " again: "
                        + String.join("; ", problems));
    }

    /** Everything wrong with a flowchart (empty = fine). Arrows join nodes of this flowchart, drawn by their step. */
    public static List<String> validate(Flowchart f)
    {
        List<String> problems = new ArrayList<>();
        if (f == null || list(f.steps()).isEmpty())
        {
            problems.add("give at least one step");
            return problems;
        }
        if (f.steps().size() > MAX_STEPS)
        {
            problems.add("at most " + MAX_STEPS + " steps");
        }
        if (f.direction() != null && !DIRECTIONS.contains(f.direction()))
        {
            problems.add("direction must be one of " + DIRECTIONS);
        }
        Set<String> ids = new HashSet<>();
        int nodes = 0;
        int edges = 0;
        for (int i = 0; i < f.steps().size(); i++)
        {
            FlowStep s = f.steps().get(i);
            String where = "step " + (i + 1);
            if (s.say() == null || s.say().isBlank())
            {
                problems.add(where + " needs 'say'");
            }
            else if (s.say().length() > WhiteboardDrawing.MAX_SAY_CHARS)
            {
                problems.add(where + "'s 'say' is longer than " + WhiteboardDrawing.MAX_SAY_CHARS + " characters");
            }
            for (FlowNode n : list(s.nodes()))
            {
                nodes++;
                if (n.id() == null || n.id().isBlank())
                {
                    problems.add(where + " has a node without an id");
                }
                else if (!ids.add(n.id()))
                {
                    problems.add("node id '" + n.id() + "' is used twice");
                }
                if (n.label() == null || n.label().isBlank() || n.label().length() > MAX_LABEL_CHARS)
                {
                    problems.add("node '" + n.id() + "' needs a label of 1-" + MAX_LABEL_CHARS + " characters");
                }
                if (n.shape() != null && !SHAPES.contains(n.shape()))
                {
                    problems.add("node '" + n.id() + "' has shape '" + n.shape() + "'; use one of " + SHAPES);
                }
            }
            for (FlowEdge e : list(s.edges()))
            {
                edges++;
                if (e.from() == null || e.to() == null || !ids.contains(e.from()) || !ids.contains(e.to()))
                {
                    problems.add(where + "'s arrow " + e.from() + " -> " + e.to() + " names a node not drawn yet "
                            + "(add it in this step or an earlier one)");
                }
                else if (e.from().equals(e.to()))
                {
                    problems.add(where + " has an arrow from '" + e.from() + "' to itself");
                }
                if (e.label() != null && e.label().length() > MAX_EDGE_LABEL_CHARS)
                {
                    problems.add(where + "'s arrow label '" + e.label() + "' is longer than " + MAX_EDGE_LABEL_CHARS
                            + " characters");
                }
            }
        }
        if (nodes == 0)
        {
            problems.add("give at least one node");
        }
        if (nodes > MAX_NODES)
        {
            problems.add("at most " + MAX_NODES + " nodes");
        }
        if (edges > MAX_EDGES)
        {
            problems.add("at most " + MAX_EDGES + " arrows");
        }
        return problems;
    }
}
