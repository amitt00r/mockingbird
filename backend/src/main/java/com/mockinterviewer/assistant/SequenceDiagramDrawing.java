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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Nikolai's {@code draw_sequence_diagram} tool: a UML-style sequence diagram he draws on the whiteboard page while
 * explaining it, in steps, each with what he says as it appears. Participants stand in a row with dashed lifelines;
 * each step adds events in time order (messages, notes, and the start, branch and end of combined fragments such as
 * loop or alt, written the way Mermaid does). The browser lays it out ({@code src/nikolaiSequence.ts}), with
 * activation bars worked out from calls and replies, so the model gives no coordinates. Like
 * {@link WhiteboardDrawing}, only Nikolai has it, and {@code clear} erases his earlier drawings first.
 */
@Component
@RequiredArgsConstructor
public class SequenceDiagramDrawing
{

    public static final String NAME = "draw_sequence_diagram";
    public static final int MAX_STEPS = 10;
    public static final int MAX_PARTICIPANTS = 8;
    public static final int MAX_EVENTS = 60;
    public static final int MAX_LABEL_CHARS = 40;
    public static final int MAX_MESSAGE_CHARS = 60;
    public static final int MAX_NOTE_CHARS = 140;
    public static final int MAX_FRAGMENT_DEPTH = 3;
    public static final List<String> PARTICIPANT_KINDS = List.of("actor", "service", "database", "queue", "external");
    public static final List<String> MESSAGE_STYLES = List.of("call", "async", "reply");
    public static final List<String> FRAGMENT_KINDS = List.of("loop", "alt", "opt", "par", "critical", "break");
    /** Fragments whose sections are split with {@code else}. */
    public static final Set<String> BRANCHING = Set.of("alt", "par");

    private final ObjectMapper json;

    /** A whole sequence diagram: who takes part (left to right) and the steps in which its events appear. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SequenceDiagram(String title, List<Participant> participants, List<SequenceStep> steps,
            Boolean numbered, Boolean clear) implements BoardDrawing
    {
        @JsonProperty("type")
        public String type()
        {
            return "sequence";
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

    /** A lifeline; {@code kind} picks its head: a stick figure, a box, a cylinder... (null = service). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Participant(String id, String label, String kind)
    {
    }

    /** What appears together, and what Nikolai says while it does. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SequenceStep(String say, List<Event> events)
    {
    }

    /** One thing in time order; exactly one of its fields is set. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Event(Message message, Note note, Fragment begin, @JsonProperty("else") String otherwise,
            Boolean end)
    {
        int fieldsSet()
        {
            return (message != null ? 1 : 0) + (note != null ? 1 : 0) + (begin != null ? 1 : 0)
                    + (otherwise != null ? 1 : 0) + (Boolean.TRUE.equals(end) ? 1 : 0);
        }
    }

    /** An arrow between lifelines ({@code from} = {@code to} is a call to itself); {@code style} null = call. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String from, String to, String label, String style)
    {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Note(String text, List<String> over)
    {
    }

    /** The start of a combined fragment (loop, alt...), with its condition. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fragment(String kind, String label)
    {
    }

    /** The tool as the chat model sees it. */
    public ChatTool tool()
    {
        Map<String, Object> participant = object(props(
                "id", str("Short id, unique in this diagram, e.g. 'api'."),
                "label", str("Name on its head, at most " + MAX_LABEL_CHARS + " characters, e.g. 'Order service'."),
                "kind", Map.of("type", "string", "enum", PARTICIPANT_KINDS, "description", "How its head is drawn: "
                        + "actor (a person, stick figure), service (box; the default), database (cylinder), queue "
                        + "(a message queue or stream), external (a third-party system, dashed box).")),
                List.of("id", "label"));
        Map<String, Object> message = object(props(
                "from", str("Participant id sending it."),
                "to", str("Participant id receiving it (the same as from for a call to itself)."),
                "label", str("What is sent, at most " + MAX_MESSAGE_CHARS + " characters, e.g. 'POST /orders', "
                        + "'201 Created', 'OrderPlaced'."),
                "style", Map.of("type", "string", "enum", MESSAGE_STYLES, "description", "call: a synchronous "
                        + "request (solid line, filled head; the receiver's activation bar starts); reply: the "
                        + "response to the latest call the sender received (dashed line; its activation ends); "
                        + "async: fire-and-forget, an event or a message put on a queue (solid line, open head). "
                        + "Default call.")),
                List.of("from", "to", "label"));
        Map<String, Object> note = object(props(
                "text", str("The note, at most " + MAX_NOTE_CHARS + " characters."),
                "over", array(Map.of("type", "string"), "One participant id, or two to span the lifelines between "
                        + "them.")), List.of("text", "over"));
        Map<String, Object> fragment = object(props(
                "kind", Map.of("type", "string", "enum", FRAGMENT_KINDS, "description", "loop (repeats), alt "
                        + "(if / else, sections split by else events), opt (only if), par (in parallel, sections "
                        + "split by else events), critical, break."),
                "label", str("Its condition, e.g. 'cache miss', 'for each shard', 'retry up to 3 times'.")),
                List.of("kind", "label"));
        Map<String, Object> event = object(props(
                "message", message,
                "note", note,
                "begin", fragment,
                "else", str("Starts the next section of the alt or par fragment that is open, with its condition, "
                        + "e.g. 'cache hit'."),
                "end", bool("True to close the innermost open fragment.")), List.of());
        Map<String, Object> step = object(props(
                "say", str("What you say aloud while this step appears: one or two plain spoken sentences "
                        + "explaining it, no markdown."),
                "events", array(event, "This step's events in time order, each object with exactly one field: "
                        + "message, note, begin, else or end. A fragment may begin in one step and end in a later "
                        + "one; every begin needs its end by the last step.")), List.of("say", "events"));
        Map<String, Object> schema = object(props(
                "title", str("A short title written above the diagram, e.g. 'Checkout flow'."),
                "participants", array(participant, "2-" + MAX_PARTICIPANTS + " participants, left to right in "
                        + "the order the flow first reaches them (the initiator, usually the user, first)."),
                "steps", array(step, "1-" + MAX_STEPS + " steps, in order."),
                "numbered", bool("True to number the messages 1, 2, 3 in order (useful when you refer to them by "
                        + "number while explaining)."),
                "clear", bool("True to erase your earlier drawings first (the user's own shapes stay). Use it "
                        + "whenever you change a diagram you drew: redraw it whole, with the changes.")),
                List.of("title", "participants", "steps"));
        String description = "Draw a UML sequence diagram on the whiteboard while you explain it: participants in a "
                + "row with lifelines, messages as arrows down the page in time order, activation bars (worked out "
                + "from calls and replies), notes and combined fragments (loop, alt/else, opt, par). The app opens "
                + "its whiteboard page and adds each step as you say its 'say' text. Use it for how a request flows "
                + "over time between components, protocols and handshakes (OAuth, TLS, two-phase commit), retries "
                + "and failure handling, or whenever the user asks for a sequence diagram; use draw_on_whiteboard "
                + "for the architecture itself. Give every call its reply (a reply answers the latest call its "
                + "sender received), keep labels short, and use async for events and queue messages. Without "
                + "'clear' it goes beside what is already on the board.";
        return new ChatTool(NAME, description, schema);
    }

    public WhiteboardDrawing.Parsed<SequenceDiagram> parse(Map<String, Object> arguments)
    {
        SequenceDiagram diagram;
        try
        {
            diagram = json.convertValue(arguments, SequenceDiagram.class);
        }
        catch (IllegalArgumentException e)
        {
            return new WhiteboardDrawing.Invalid<>("The diagram could not be read: " + e.getMessage());
        }
        List<String> problems = validate(diagram);
        return problems.isEmpty() ? new WhiteboardDrawing.Valid<>(diagram)
                : new WhiteboardDrawing.Invalid<>("Fix the diagram and call " + NAME + " again: "
                        + String.join("; ", problems));
    }

    /** Everything wrong with a diagram (empty = fine). Fragments may span steps but must be closed by the end. */
    public static List<String> validate(SequenceDiagram d)
    {
        List<String> problems = new ArrayList<>();
        if (d == null || list(d.steps()).isEmpty())
        {
            problems.add("give at least one step");
            return problems;
        }
        if (d.steps().size() > MAX_STEPS)
        {
            problems.add("at most " + MAX_STEPS + " steps");
        }
        Set<String> ids = new HashSet<>();
        List<Participant> participants = list(d.participants());
        if (participants.size() < 2 || participants.size() > MAX_PARTICIPANTS)
        {
            problems.add("give 2-" + MAX_PARTICIPANTS + " participants");
        }
        for (Participant p : participants)
        {
            if (p.id() == null || p.id().isBlank())
            {
                problems.add("a participant has no id");
            }
            else if (!ids.add(p.id()))
            {
                problems.add("participant id '" + p.id() + "' is used twice");
            }
            if (p.label() == null || p.label().isBlank() || p.label().length() > MAX_LABEL_CHARS)
            {
                problems.add("participant '" + p.id() + "' needs a label of 1-" + MAX_LABEL_CHARS + " characters");
            }
            if (p.kind() != null && !PARTICIPANT_KINDS.contains(p.kind()))
            {
                problems.add("participant '" + p.id() + "' has kind '" + p.kind() + "'; use one of "
                        + PARTICIPANT_KINDS);
            }
        }

        Deque<String> open = new ArrayDeque<>();
        int events = 0;
        int messages = 0;
        for (int i = 0; i < d.steps().size(); i++)
        {
            SequenceStep s = d.steps().get(i);
            String where = "step " + (i + 1);
            if (s.say() == null || s.say().isBlank())
            {
                problems.add(where + " needs 'say'");
            }
            else if (s.say().length() > WhiteboardDrawing.MAX_SAY_CHARS)
            {
                problems.add(where + "'s 'say' is longer than " + WhiteboardDrawing.MAX_SAY_CHARS + " characters");
            }
            if (list(s.events()).isEmpty())
            {
                problems.add(where + " has no events");
            }
            for (Event e : list(s.events()))
            {
                events++;
                if (e.fieldsSet() != 1)
                {
                    problems.add(where + " has an event without exactly one of message, note, begin, else, end");
                    continue;
                }
                if (e.message() != null)
                {
                    messages++;
                    Message m = e.message();
                    for (String end : new String[] {m.from(), m.to()})
                    {
                        if (end == null || !ids.contains(end))
                        {
                            problems.add(where + "'s message '" + m.label() + "' names '" + end
                                    + "', which is not a participant");
                        }
                    }
                    if (m.label() == null || m.label().isBlank() || m.label().length() > MAX_MESSAGE_CHARS)
                    {
                        problems.add(where + " has a message without a label of 1-" + MAX_MESSAGE_CHARS
                                + " characters");
                    }
                    if (m.style() != null && !MESSAGE_STYLES.contains(m.style()))
                    {
                        problems.add(where + " has message style '" + m.style() + "'; use one of " + MESSAGE_STYLES);
                    }
                }
                else if (e.note() != null)
                {
                    Note n = e.note();
                    if (n.text() == null || n.text().isBlank() || n.text().length() > MAX_NOTE_CHARS)
                    {
                        problems.add(where + " has a note without text of 1-" + MAX_NOTE_CHARS + " characters");
                    }
                    List<String> over = list(n.over());
                    if (over.isEmpty() || over.size() > 2 || !ids.containsAll(over))
                    {
                        problems.add(where + "'s note must be over one or two participants");
                    }
                }
                else if (e.begin() != null)
                {
                    String kind = e.begin().kind();
                    if (kind == null || !FRAGMENT_KINDS.contains(kind))
                    {
                        problems.add(where + " begins a fragment of kind '" + kind + "'; use one of "
                                + FRAGMENT_KINDS);
                    }
                    open.push(kind == null ? "" : kind);
                    if (open.size() > MAX_FRAGMENT_DEPTH)
                    {
                        problems.add(where + " nests fragments deeper than " + MAX_FRAGMENT_DEPTH);
                    }
                }
                else if (e.otherwise() != null)
                {
                    if (open.isEmpty() || !BRANCHING.contains(open.peek()))
                    {
                        problems.add(where + " has an else outside an alt or par fragment");
                    }
                }
                else if (open.isEmpty())
                {
                    problems.add(where + " ends a fragment that was never begun");
                }
                else
                {
                    open.pop();
                }
            }
        }
        if (!open.isEmpty())
        {
            problems.add(open.size() + " fragment(s) begun but never ended");
        }
        if (messages == 0)
        {
            problems.add("give at least one message");
        }
        if (events > MAX_EVENTS)
        {
            problems.add("at most " + MAX_EVENTS + " events");
        }
        return problems;
    }
}
