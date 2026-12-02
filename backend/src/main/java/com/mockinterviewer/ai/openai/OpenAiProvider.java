package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.AiContent;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiResult;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.common.AiResponseException;
import com.openai.client.OpenAIClient;
import com.openai.models.chat.completions.ChatCompletion.Choice.FinishReason;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.StructuredChatCompletion;
import com.openai.models.chat.completions.StructuredChatCompletionCreateParams;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Structured requests to OpenAI (or any OpenAI-compatible server, via {@code base-url}) through the Chat Completions
 * API, with strict structured outputs from the {@code AiOutputs} records.
 */
@Slf4j
@RequiredArgsConstructor
public class OpenAiProvider implements AiProvider
{

    private final OpenAIClient client;
    private final OpenAiRequests requests;

    @Override
    public String displayName()
    {
        return "OpenAI";
    }

    @Override
    public String apiKeyVariable()
    {
        return "OPENAI_API_KEY";
    }

    @Override
    public <T> AiResult<T> structured(Class<T> type, AiAction action, String system, List<AiContent> content,
            String label)
    {
        String model = requests.model(action);
        StructuredChatCompletionCreateParams.Builder<T> params = ChatCompletionCreateParams.builder()
                .model(model)
                .maxCompletionTokens(action.getMaxReplyTokens())
                .addSystemMessage(system)
                .addUserMessageOfArrayOfContentParts(content.stream().map(OpenAiContentParts::of).toList())
                .responseFormat(type)
                .reasoningEffort(requests.reasoningEffort(action));

        long startedNanos = System.nanoTime();
        StructuredChatCompletion<T> response = client.chat().completions().create(params.build(),
                requests.options(action));
        if (response.choices().isEmpty())
        {
            throw new AiResponseException("The AI returned no usable output.");
        }
        var choice = response.choices().getFirst();
        FinishReason finish = choice.finishReason();
        TokenUsage usage = OpenAiRequests.usage(response.usage());
        requests.logCall(action, label, model, startedNanos, usage, finish);

        if (choice.message().refusal().filter(r -> !r.isBlank()).isPresent()
                || FinishReason.CONTENT_FILTER.equals(finish))
        {
            throw new AiResponseException("The AI declined to continue this interview.");
        }
        if (FinishReason.LENGTH.equals(finish))
        {
            throw new AiResponseException("The AI response was cut off. Please try again.");
        }
        try
        {
            return new AiResult<>(choice.message().content()
                    .orElseThrow(() -> new AiResponseException("The AI returned no usable output.")), usage);
        }
        catch (AiResponseException e)
        {
            throw e;
        }
        catch (RuntimeException e)
        {
            log.warn("Could not parse {} output: {}", label, e.getMessage());
            throw new AiResponseException("The AI returned output in an unexpected shape. Please try again.");
        }
    }
}
