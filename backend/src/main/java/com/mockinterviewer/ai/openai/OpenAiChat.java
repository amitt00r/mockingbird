package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatStep;
import com.mockinterviewer.ai.chat.ToolCall;
import com.mockinterviewer.ai.chat.ToolOutcome;
import com.mockinterviewer.common.AiResponseException;
import com.openai.client.OpenAIClient;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletion.Choice.FinishReason;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionMessage;
import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionMessageToolCall;
import com.openai.models.chat.completions.ChatCompletionSystemMessageParam;
import com.openai.models.chat.completions.ChatCompletionTool;
import com.openai.models.chat.completions.ChatCompletionToolMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import java.util.ArrayList;
import java.util.List;

/** A chat with OpenAI. The system prompt is the first message and is never rolled back. */
class OpenAiChat implements Chat
{

    private final OpenAIClient client;
    private final OpenAiRequests requests;
    private final AiAction action;
    private final List<ChatCompletionTool> tools;
    private final List<ChatCompletionMessageParam> messages = new ArrayList<>();

    OpenAiChat(OpenAIClient client, OpenAiRequests requests, AiAction action, String system,
            List<ChatCompletionTool> tools)
    {
        this.client = client;
        this.requests = requests;
        this.action = action;
        this.tools = tools;
        messages.add(ChatCompletionMessageParam.ofSystem(
                ChatCompletionSystemMessageParam.builder().content(system).build()));
    }

    @Override
    public void addUserMessage(String text)
    {
        messages.add(ChatCompletionMessageParam.ofUser(ChatCompletionUserMessageParam.builder().content(text).build()));
    }

    @Override
    public void addToolResults(List<ToolOutcome> results)
    {
        for (ToolOutcome r : results)
        {
            messages.add(ChatCompletionMessageParam.ofTool(ChatCompletionToolMessageParam.builder()
                    .toolCallId(r.toolCallId())
                    .content(r.error() ? "Error: " + r.text() : r.text())
                    .build()));
        }
    }

    @Override
    public ChatStep send()
    {
        String model = requests.model(action);
        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(model)
                .maxCompletionTokens(action.getMaxReplyTokens())
                .messages(messages)
                .tools(tools)
                .reasoningEffort(requests.reasoningEffort(action))
                .build();

        long started = System.nanoTime();
        ChatCompletion response = client.chat().completions().create(params, requests.options(action));
        if (response.choices().isEmpty())
        {
            throw new AiResponseException("The AI returned no usable output.");
        }
        ChatCompletion.Choice choice = response.choices().getFirst();
        FinishReason finish = choice.finishReason();
        TokenUsage usage = OpenAiRequests.usage(response.usage());
        requests.logCall(action, "chat call", model, started, usage, finish);
        if (FinishReason.LENGTH.equals(finish))
        {
            throw new AiResponseException("The reply was cut off. Please try again.");
        }
        ChatCompletionMessage message = choice.message();
        messages.add(ChatCompletionMessageParam.ofAssistant(message.toParam()));

        boolean refused = message.refusal().filter(r -> !r.isBlank()).isPresent()
                || FinishReason.CONTENT_FILTER.equals(finish);
        List<ToolCall> calls = message.toolCalls().orElse(List.of()).stream()
                .filter(ChatCompletionMessageToolCall::isFunction)
                .map(ChatCompletionMessageToolCall::asFunction)
                .map(OpenAiTools::toCall)
                .toList();
        return new ChatStep(message.content().orElse("").strip(), calls, refused, usage);
    }

    @Override
    public int checkpoint()
    {
        return messages.size();
    }

    @Override
    public void rollback(int checkpoint)
    {
        messages.subList(Math.max(1, checkpoint), messages.size()).clear();
    }
}
