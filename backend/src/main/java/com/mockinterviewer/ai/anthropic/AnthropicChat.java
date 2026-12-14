package com.mockinterviewer.ai.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.ToolUnion;
import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatStep;
import com.mockinterviewer.ai.chat.ToolCall;
import com.mockinterviewer.ai.chat.ToolOutcome;
import com.mockinterviewer.common.AiResponseException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A chat with Claude. Each response is stored with {@code toParam()}, so thinking blocks replay unchanged, and
 * automatic caching reads the system prompt, tools and history so far from the cache on every request.
 */
class AnthropicChat implements Chat
{

    private final AnthropicClient client;
    private final AnthropicRequests requests;
    private final AiAction action;
    private final String system;
    private final List<ToolUnion> tools;
    private final List<MessageParam> messages = new ArrayList<>();

    AnthropicChat(AnthropicClient client, AnthropicRequests requests, AiAction action, String system,
            List<Tool> tools)
    {
        this.client = client;
        this.requests = requests;
        this.action = action;
        this.system = system;
        this.tools = tools.stream().map(ToolUnion::ofTool).toList();
    }

    @Override
    public void addUserMessage(String text)
    {
        messages.add(MessageParam.ofUser(text));
    }

    @Override
    public void addToolResults(List<ToolOutcome> results)
    {
        messages.add(MessageParam.ofUserOfContentBlockParams(results.stream()
                .map(r -> ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                        .toolUseId(r.toolCallId())
                        .content(r.text())
                        .isError(r.error())
                        .build()))
                .toList()));
    }

    @Override
    public ChatStep send()
    {
        String model = requests.model(action);
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(action.getMaxReplyTokens())
                .system(system)
                .tools(tools)
                .messages(messages)
                // One hour: chats often pause for more than 5 minutes (he draws and talks, the user reads and
                // thinks), and each lapse would write the whole history to the cache again.
                .cacheControl(CacheControlEphemeral.builder().ttl(CacheControlEphemeral.Ttl.TTL_1H).build())
                .outputConfig(OutputConfig.builder().effort(requests.effort(action)).build());
        AnthropicRequests.withRefusalFallback(params, model);
        long started = System.nanoTime();
        Message response = client.messages().create(params.build(), requests.options(action));
        TokenUsage usage = AnthropicRequests.usage(response.usage());
        StopReason stop = response.stopReason().orElse(null);
        requests.logCall(action, "chat call", model, started, usage, stop);
        if (StopReason.MAX_TOKENS.equals(stop))
        {
            throw new AiResponseException("The reply was cut off. Please try again.");
        }
        messages.add(response.toParam());

        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(TextBlock::text)
                .collect(Collectors.joining("\n\n"))
                .strip();
        List<ToolCall> calls = StopReason.TOOL_USE.equals(stop)
                ? response.content().stream().flatMap(block -> block.toolUse().stream()).map(AnthropicTools::toCall)
                        .toList()
                : List.of();
        return new ChatStep(text, calls, StopReason.REFUSAL.equals(stop), usage);
    }

    @Override
    public int checkpoint()
    {
        return messages.size();
    }

    @Override
    public void rollback(int checkpoint)
    {
        messages.subList(checkpoint, messages.size()).clear();
    }
}
