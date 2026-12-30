package com.mockinterviewer.ai.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.StructuredTextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.AiContent;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiResult;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.common.AiResponseException;
import java.util.List;
import lombok.RequiredArgsConstructor;

/** Structured requests to Claude through the Messages API, with explicit prompt caching at the breakpoints. */
@RequiredArgsConstructor
public class AnthropicProvider implements AiProvider
{

    private final AnthropicClient client;
    private final AnthropicRequests requests;

    @Override
    public String displayName()
    {
        return "Claude";
    }

    @Override
    public String apiKeyVariable()
    {
        return "ANTHROPIC_API_KEY";
    }

    @Override
    public <T> AiResult<T> structured(Class<T> type, AiAction action, String system, List<AiContent> content,
            String label)
    {
        String model = requests.model(action);
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(action.getMaxReplyTokens())
                .systemOfTextBlockParams(List.of(TextBlockParam.builder().text(system).build()))
                .addUserMessageOfContentBlockParams(content.stream().map(AnthropicContentBlocks::of).toList());
        AnthropicRequests.withRefusalFallback(params, model);
        StructuredMessageCreateParams<T> structured = params.outputConfig(StructuredOutputConfig.<T>builder()
                .format(type).effort(requests.effort(action)).build()).build();

        long startedNanos = System.nanoTime();
        StructuredMessage<T> response = client.messages().create(structured, requests.options(action));
        TokenUsage usage = AnthropicRequests.usage(response.usage());
        StopReason stop = response.stopReason().orElse(null);
        requests.logCall(action, label, model, startedNanos, usage, stop);
        if (StopReason.REFUSAL.equals(stop))
        {
            throw new AiResponseException("The AI declined to continue this interview.");
        }
        if (StopReason.MAX_TOKENS.equals(stop))
        {
            throw new AiResponseException("The AI response was cut off. Please try again.");
        }
        if (AnthropicRequests.SCHEMA_ENFORCEMENT_FAILED.equals(stop))
        {
            throw new AiResponseException("The AI response was not in the expected format. Please try again.");
        }
        T value = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(StructuredTextBlock::text)
                .findFirst()
                .orElseThrow(() -> new AiResponseException("The AI returned no usable output."));
        return new AiResult<>(value, usage);
    }
}
