package com.mockinterviewer.assistant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.PromptTemplates;
import com.mockinterviewer.ai.chat.ChatTool;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Nikolai's {@code draw_on_whiteboard} tool: a diagram he draws on the app's whiteboard page while explaining, in
 * steps, each with what he says as it appears. Only Nikolai has it (MCP clients have no board, so it is not in
 * {@link AssistantTools}); the browser lays it out and plays it ({@code src/nikolaiDiagram.ts}). Positions are a
 * coarse grid flowing top to bottom (a tall, narrow diagram stays clear of the chat window), so the model never does
 * pixel maths; components are named from our Core icon set
 * ({@code prompts/assistant/whiteboard-components.txt}).
 */
@Component
@RequiredArgsConstructor
public class WhiteboardDrawing
{

    public static final String NAME = "draw_on_whiteboard";
    public static final int MAX_STEPS = 10;
    public static final int MAX_NODES = 40;
    public static final int MAX_EDGES = 60;
    public static final int MAX_LABEL_CHARS = 40;
    public static final int MAX_SAY_CHARS = 400;
    public static final int MAX_GRID = 12;

    /** The icon names the browser can draw, by category, one line each. */
    public static final String COMPONENTS = PromptTemplates.text("assistant/whiteboard-components");

    private final ObjectMapper json;

    /** A whole drawing: a title and its steps, in the order they appear. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Drawing(String title, List<Step> steps)
    {
    }

    /** What appears together, and what Nikolai says while it does. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Step(String say, List<Node> nodes, List<Edge> edges, List<Group> groups)
    {
    }

    /** A component at a grid cell; {@code component} null means a labelled box. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Node(String id, String label, String component, Integer col, Integer row)
    {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Edge(String from, String to, String label, Boolean dashed, Boolean both)
    {
    }

    /** A dashed boundary around some nodes (a region, a VPC, "write path"...). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Group(String label, List<String> nodes)
    {
    }

    /** The tool as the chat model sees it. */
    public ChatTool tool()
    {
        Map<String, Object> node = object(props(
                "id", str("Short unique id, e.g. 'api'. Reuse an id from the board outline to refer to a node "
                        + "already drawn."),
                "label", str("What the box says, at most " + MAX_LABEL_CHARS + " characters, e.g. 'URL service'."),
                "component", str("Icon to draw, exactly one of the names below; leave out for a plain labelled box."),
                "col", integer("Grid column, 0-" + MAX_GRID + ", for things side by side in the same layer; keep "
                        + "the diagram narrow (at most 3 columns, 4 when unavoidable)."),
                "row", integer("Grid row, 0-" + MAX_GRID + ". Flow goes top to bottom: clients in row 0, then edge "
                        + "(DNS, CDN, load balancer, gateway), services, data stores, async workers below.")),
                List.of("id", "label", "col", "row"));
        Map<String, Object> edge = object(props(
                "from", str("Node id the arrow starts at."),
                "to", str("Node id the arrow points to."),
                "label", str("Optional short label, e.g. 'writes', 'cache miss'."),
                "dashed", bool("Dashed for async or optional flows."),
                "both", bool("Arrowheads at both ends.")), List.of("from", "to"));
        Map<String, Object> group = object(props(
                "label", str("Boundary name, e.g. 'Region us-east', 'Write path'."),
                "nodes", array(Map.of("type", "string"), "Ids of the nodes inside.")), List.of("label", "nodes"));
        Map<String, Object> step = object(props(
                "say", str("What you say aloud while this step appears: one or two plain spoken sentences "
                        + "explaining it, no markdown."),
                "nodes", array(node, "Nodes this step adds."),
                "edges", array(edge, "Arrows this step adds; they may connect to nodes of earlier steps."),
                "groups", array(group, "Boundaries this step adds.")), List.of("say"));
        Map<String, Object> schema = object(props(
                "title", str("A short title written above the diagram, e.g. 'URL shortener'."),
                "steps", array(step, "1-" + MAX_STEPS + " steps, in order.")), List.of("title", "steps"));
        String description = "Draw a diagram on the whiteboard while you explain it: the app opens its whiteboard "
                + "page and adds each step as you say its 'say' text, so the picture builds up as you talk. Use it to "
                + "explain an architecture, a system design or a data flow, or whenever the user asks you to draw. It "
                + "never erases what is already on the board. Component icons you can use (anything else is a "
                + "labelled box):\n" + COMPONENTS;
        return new ChatTool(NAME, description, schema);
    }

    /** The model's arguments as a drawing, or the problems with them, for the model to fix. */
    public sealed interface Parsed permits Valid, Invalid
    {
    }

    public record Valid(Drawing drawing) implements Parsed
    {
    }

    public record Invalid(String message) implements Parsed
    {
    }

    public Parsed parse(Map<String, Object> arguments)
    {
        Drawing drawing;
        try
        {
            drawing = json.convertValue(arguments, Drawing.class);
        }
        catch (IllegalArgumentException e)
        {
            return new Invalid("The drawing could not be read: " + e.getMessage());
        }
        List<String> problems = validate(drawing);
        return problems.isEmpty() ? new Valid(drawing)
                : new Invalid("Fix the drawing and call " + NAME + " again: " + String.join("; ", problems));
    }

    /** Everything wrong with a drawing (empty = fine). Edges and groups may name nodes from earlier drawings. */
    public static List<String> validate(Drawing d)
    {
        List<String> problems = new ArrayList<>();
        if (d == null || d.steps() == null || d.steps().isEmpty())
        {
            problems.add("give at least one step");
            return problems;
        }
        if (d.steps().size() > MAX_STEPS)
        {
            problems.add("at most " + MAX_STEPS + " steps");
        }
        Set<String> ids = new HashSet<>();
        int nodes = 0;
        int edges = 0;
        for (int i = 0; i < d.steps().size(); i++)
        {
            Step s = d.steps().get(i);
            String where = "step " + (i + 1);
            if (s.say() == null || s.say().isBlank())
            {
                problems.add(where + " needs 'say'");
            }
            else if (s.say().length() > MAX_SAY_CHARS)
            {
                problems.add(where + "'s 'say' is longer than " + MAX_SAY_CHARS + " characters");
            }
            for (Node n : list(s.nodes()))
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
                if (n.col() == null || n.row() == null || n.col() < 0 || n.row() < 0 || n.col() > MAX_GRID
                        || n.row() > MAX_GRID)
                {
                    problems.add("node '" + n.id() + "' needs col and row between 0 and " + MAX_GRID);
                }
            }
            for (Edge e : list(s.edges()))
            {
                edges++;
                if (e.from() == null || e.to() == null || e.from().isBlank() || e.to().isBlank())
                {
                    problems.add(where + " has an arrow without 'from' and 'to'");
                }
            }
            for (Group g : list(s.groups()))
            {
                if (g.label() == null || g.label().isBlank() || list(g.nodes()).isEmpty())
                {
                    problems.add(where + " has a group without a label or nodes");
                }
            }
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

    /** Two drawings in one reply play as one: the second's steps follow the first's. */
    public static Drawing append(Drawing first, Drawing next)
    {
        if (first == null)
        {
            return next;
        }
        List<Step> steps = new ArrayList<>(first.steps());
        steps.addAll(next.steps());
        return new Drawing(first.title(), steps);
    }

    private static <T> List<T> list(List<T> items)
    {
        return items == null ? List.of() : items;
    }

    private static Map<String, Object> object(Map<String, Object> properties, List<String> required)
    {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> props(Object... pairs)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2)
        {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return m;
    }

    private static Map<String, Object> str(String description)
    {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> integer(String description)
    {
        return Map.of("type", "integer", "description", description, "minimum", 0, "maximum", MAX_GRID);
    }

    private static Map<String, Object> bool(String description)
    {
        return Map.of("type", "boolean", "description", description);
    }

    private static Map<String, Object> array(Map<String, Object> items, String description)
    {
        return Map.of("type", "array", "items", items, "description", description);
    }
}
