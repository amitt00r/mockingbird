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

/** Nikolai's whiteboard: the draw tool is offered, handled by the chat loop and returned with the reply. */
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
    }, tools, mock(CandidateService.class), new WhiteboardDrawing(new ObjectMapper()));

    private static ChatStep draws(Map<String, Object> arguments)
    {
        return new ChatStep("", List.of(new ToolCall("t1", "draw_on_whiteboard", arguments)), false, TokenUsage.NONE);
    }

    private static ChatStep says(String text)
    {
        return new ChatStep(text, List.of(), false, TokenUsage.NONE);
    }

    @Test
    void drawsWhileExplainingAndSeesTheBoard()
    {
        script.add(draws(Map.of("title", "x", "steps", List.of(Map.of("say", "")))));
        script.add(draws(Map.of("title", "URL shortener", "steps", List.of(
                WhiteboardDrawingTest.step("Clients call the service.",
                        List.of(WhiteboardDrawingTest.node("api", "URL service", 2, 0)), List.of())))));
        script.add(says("There you have it."));

        ChatReply reply = nikolai.chat(new ChatRequest(null, "explain a url shortener", null, null, null,
                "Components: Relational DB"));

        assertThat(offered).extracting(ChatTool::name).contains("draw_on_whiteboard");
        assertThat(userMessages.get(0)).contains("<whiteboard>\nComponents: Relational DB\n</whiteboard>");
        // the broken drawing went back to the model as an error, the fixed one was drawn
        assertThat(toolResults).extracting(ToolOutcome::error).containsExactly(true, false);
        assertThat(toolResults.get(1).text()).startsWith("Drawn: 1 steps.");
        assertThat(reply.reply()).isEqualTo("There you have it.");
        assertThat(reply.drawing().title()).isEqualTo("URL shortener");
        assertThat(reply.drawing().steps().get(0).say()).isEqualTo("Clients call the service.");
        assertThat(reply.toolsUsed()).containsExactly("draw_on_whiteboard", "draw_on_whiteboard");
    }

    @Test
    void repliesWithoutADrawingWhenNothingIsDrawn()
    {
        script.add(says("Privet."));
        ChatReply reply = nikolai.chat(new ChatRequest(null, "hi", null, null, null, null));
        assertThat(reply.drawing()).isNull();
        assertThat(userMessages.get(0)).doesNotContain("whiteboard");
    }
}
