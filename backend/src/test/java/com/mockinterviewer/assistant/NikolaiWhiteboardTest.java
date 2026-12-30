package com.mockinterviewer.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatStep;
import com.mockinterviewer.ai.chat.ChatTool;
import com.mockinterviewer.ai.chat.ToolCall;
import com.mockinterviewer.ai.chat.ToolOutcome;
import com.mockinterviewer.assistant.NikolaiService.ChatReply;
import com.mockinterviewer.assistant.NikolaiService.ChatRequest;
import com.mockinterviewer.candidate.CandidateService;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Nikolai's whiteboard: the draw and read tools are offered and handled by the chat loop, the drawing is returned with
 * the reply, and the board's outline reaches him only through read_whiteboard.
 */
class NikolaiWhiteboardTest
{

    private final List<String> userMessages = new ArrayList<>();
    private final List<ToolOutcome> toolResults = new ArrayList<>();
    private final List<ChatTool> offered = new ArrayList<>();
    private final Deque<ChatStep> script = new ArrayDeque<>();
    private final AssistantTools tools = mock(AssistantTools.class);

    private final NikolaiService nikolai = new NikolaiService((action, system, toolList) ->
    {
        offered.addAll(toolList);
        return new Chat()
        {
            @Override
            public void addUserMessage(String text)
            {
                userMessages.add(text);
            }

            @Override
            public void addToolResults(List<ToolOutcome> results)
            {
                toolResults.addAll(results);
            }

            @Override
            public ChatStep send()
            {
                return script.removeFirst();
            }

            @Override
            public int checkpoint()
            {
                return 0;
            }

            @Override
            public void rollback(int checkpoint)
            {
            }
        };
    }, tools, mock(CandidateService.class), new WhiteboardDrawing(new ObjectMapper()),
            new SequenceDiagramDrawing(new ObjectMapper()), new FlowchartDrawing(new ObjectMapper()));

    private static ChatStep draws(Map<String, Object> arguments)
    {
        return calls("draw_on_whiteboard", arguments);
    }

    private static ChatStep calls(String tool, Map<String, Object> arguments)
    {
        return new ChatStep("", List.of(new ToolCall("t1", tool, arguments)), false, TokenUsage.NONE);
    }

    private static ChatStep says(String text)
    {
        return new ChatStep(text, List.of(), false, TokenUsage.NONE);
    }

    private static ChatStep reads()
    {
        return new ChatStep("", List.of(new ToolCall("r1", "read_whiteboard", Map.of())), false, TokenUsage.NONE);
    }

    @Test
    void drawsWhileExplaining()
    {
        script.add(draws(Map.of("title", "x", "steps", List.of(Map.of("say", "")))));
        script.add(draws(Map.of("title", "URL shortener", "steps", List.of(
                WhiteboardDrawingTest.step("Clients call the service.",
                        List.of(WhiteboardDrawingTest.node("api", "URL service", 2, 0)), List.of())))));
        script.add(says("There you have it."));

        ChatReply reply = nikolai.chat(new ChatRequest(null, "explain a url shortener", null, null, null,
                "Components: Relational DB"));

        assertThat(offered).extracting(ChatTool::name).contains("draw_on_whiteboard", "draw_sequence_diagram",
                "draw_flowchart", "read_whiteboard");
        assertThat(userMessages.get(0)).contains("[The whiteboard page is open; read_whiteboard shows what is on it.]")
                .doesNotContain("Relational DB");
        // the broken drawing went back to the model as an error, the fixed one was drawn
        assertThat(toolResults).extracting(ToolOutcome::error).containsExactly(true, false);
        assertThat(toolResults.get(1).text()).startsWith("Drawn: 1 steps.");
        assertThat(reply.reply()).isEqualTo("There you have it.");
        assertThat(reply.drawings()).hasSize(1);
        var drawing = (WhiteboardDrawing.Drawing) reply.drawings().get(0);
        assertThat(drawing.title()).isEqualTo("URL shortener");
        assertThat(drawing.steps().get(0).say()).isEqualTo("Clients call the service.");
        assertThat(reply.toolsUsed()).containsExactly("draw_on_whiteboard", "draw_on_whiteboard");
    }

    @Test
    void repliesWithoutADrawingWhenNothingIsDrawn()
    {
        script.add(says("Privet."));
        ChatReply reply = nikolai.chat(new ChatRequest(null, "hi", null, null, null, null));
        assertThat(reply.drawings()).isEmpty();
        assertThat(userMessages.get(0)).doesNotContain("whiteboard");
    }

    @Test
    void drawsASequenceDiagramAndAFlowchartInOrder() throws Exception
    {
        script.add(calls("draw_sequence_diagram", SequenceDiagramDrawingTest.login()));
        script.add(calls("draw_flowchart", FlowchartDrawingTest.cacheLookup()));
        script.add(says("Clear?"));

        ChatReply reply = nikolai.chat(new ChatRequest(null, "show me login and the cache check", null, null, null,
                null));

        assertThat(toolResults).extracting(ToolOutcome::error).containsExactly(false, false);
        assertThat(reply.drawings()).extracting(BoardDrawing::title).containsExactly("Login", "Cache lookup");
        // the browser tells them apart by their type
        String json = new ObjectMapper().writeValueAsString(reply);
        assertThat(json).contains("\"type\":\"sequence\"", "\"type\":\"flowchart\"", "\"else\":\"wrong password\"");
    }

    @Test
    void readsTheBoardOnlyWhenAskedAndIsToldOnceItIsOpen()
    {
        script.add(says("Da."));
        script.add(reads());
        script.add(says("Your cache sits in the right place."));
        script.add(reads());
        script.add(says("Open the whiteboard first."));

        String id = nikolai.chat(new ChatRequest(null, "hi", null, null, null, "Components: Cache")).conversationId();
        nikolai.chat(new ChatRequest(id, "review my design", null, null, null, "Components: Cache, Relational DB"));
        nikolai.chat(new ChatRequest(id, "and now?", null, null, null, null));

        // the note goes with the first message only, never the outline itself
        assertThat(userMessages).hasSize(3);
        assertThat(userMessages.get(0)).contains("read_whiteboard");
        assertThat(userMessages.subList(1, 3)).noneMatch(m -> m.contains("whiteboard") || m.contains("Cache"));
        assertThat(toolResults.get(0).text()).contains("<whiteboard>\nComponents: Cache, Relational DB\n</whiteboard>");
        assertThat(toolResults.get(1).text()).contains("not open");
    }

    @Test
    void opensAReferencePageAtASection()
    {
        // a section of the wrong page is refused, then the right one becomes the reply's address and link
        script.add(calls("open_reference_page", Map.of("page", "BIG_O", "section", "latency")));
        script.add(calls("open_reference_page", Map.of("page", "ESTIMATION", "section", "practice")));
        script.add(says("Here it is."));

        ChatReply reply = nikolai.chat(new ChatRequest(null, "test me on estimation", null, null, null, null));

        assertThat(offered).extracting(ChatTool::name).contains("open_reference_page");
        // latency is not on the Big O page
        assertThat(toolResults).extracting(ToolOutcome::error).containsExactly(true, false);
        assertThat(reply.navigateTo()).isEqualTo("/problems?tab=design&view=reference#practice");
        assertThat(reply.links()).extracting(NikolaiService.Link::label).containsExactly("Back-of-the-envelope estimation");
    }
}
