package com.mockinterviewer.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.assistant.SequenceDiagramDrawing.SequenceDiagram;
import com.mockinterviewer.assistant.WhiteboardDrawing.Invalid;
import com.mockinterviewer.assistant.WhiteboardDrawing.Valid;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SequenceDiagramDrawingTest
{

    private final SequenceDiagramDrawing tool = new SequenceDiagramDrawing(new ObjectMapper());

    static Map<String, Object> participant(String id, String label, String kind)
    {
        return Map.of("id", id, "label", label, "kind", kind);
    }

    static Map<String, Object> message(String from, String to, String label, String style)
    {
        return Map.of("message", Map.of("from", from, "to", to, "label", label, "style", style));
    }

    /** A login: a call, an alt fragment over two steps with an else, a note and replies. */
    static Map<String, Object> login()
    {
        return Map.of("title", "Login", "numbered", true, "participants", List.of(
                participant("user", "User", "actor"), participant("api", "Auth service", "service"),
                participant("db", "Users DB", "database")), "steps", List.of(
                Map.of("say", "The user posts their credentials.", "events", List.of(
                        message("user", "api", "POST /login", "call"),
                        message("api", "db", "find user", "call"),
                        message("db", "api", "user row", "reply"),
                        Map.of("begin", Map.of("kind", "alt", "label", "password matches")))),
                Map.of("say", "Then it answers either way.", "events", List.of(
                        message("api", "api", "sign JWT", "call"),
                        message("api", "user", "200 + token", "reply"),
                        Map.of("else", "wrong password"),
                        message("api", "user", "401", "reply"),
                        Map.of("end", true),
                        Map.of("note", Map.of("text", "Tokens expire in 15 minutes", "over", List.of("user", "api")))))));
    }

    @Test
    void readsAValidDiagram()
    {
        var parsed = tool.parse(login());
        assertThat(parsed).isInstanceOf(Valid.class);
        SequenceDiagram d = ((Valid<SequenceDiagram>) parsed).drawing();
        assertThat(d.participants()).extracting(SequenceDiagramDrawing.Participant::kind)
                .containsExactly("actor", "service", "database");
        assertThat(d.steps().get(1).events().get(2).otherwise()).isEqualTo("wrong password");
        assertThat(d.steps().get(0).events().get(3).begin().kind()).isEqualTo("alt");
        assertThat(d.numbered()).isTrue();
        assertThat(d.stepCount()).isEqualTo(2);
    }

    @Test
    void reportsUnknownParticipantsAndUnbalancedFragments()
    {
        var parsed = tool.parse(Map.of("title", "x", "participants", List.of(
                participant("a", "A", "robot"), participant("b", "B", "service")), "steps", List.of(
                Map.of("say", "Go.", "events", List.of(
                        message("a", "c", "ping", "call"),
                        Map.of("else", "never"),
                        Map.of("begin", Map.of("kind", "loop", "label", "forever")),
                        Map.of("message", Map.of("from", "a", "to", "b", "label", "x"), "end", true))))));
        assertThat(((Invalid<SequenceDiagram>) parsed).message()).contains(
                "kind 'robot'", "names 'c', which is not a participant", "else outside an alt or par fragment",
                "without exactly one of", "1 fragment(s) begun but never ended");
    }

    @Test
    void needsAtLeastOneMessageAndTwoParticipants()
    {
        var parsed = tool.parse(Map.of("title", "x", "participants", List.of(participant("a", "A", "actor")),
                "steps", List.of(Map.of("say", "Hm.", "events", List.of(
                        Map.of("note", Map.of("text", "thinking", "over", List.of("a"))))))));
        assertThat(((Invalid<SequenceDiagram>) parsed).message()).contains("give 2-", "at least one message");
    }

    @Test
    void aClearingDrawingReplacesTheOnesBeforeIt()
    {
        SequenceDiagram first = ((Valid<SequenceDiagram>) tool.parse(login())).drawing();
        SequenceDiagram redraw = new SequenceDiagram("Login", first.participants(), first.steps(), null, true);
        var arch = new WhiteboardDrawing.Drawing("A", List.of(new WhiteboardDrawing.Step("one", null, null, null)));
        assertThat(BoardDrawing.append(List.of(arch), first)).containsExactly(arch, first);
        assertThat(BoardDrawing.append(List.of(arch, first), redraw)).containsExactly(redraw);
        // two architecture drawings in a row play as one
        assertThat(BoardDrawing.append(List.of(arch), arch)).hasSize(1);
    }
}
