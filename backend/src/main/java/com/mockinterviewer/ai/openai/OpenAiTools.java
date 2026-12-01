package com.mockinterviewer.ai.openai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.chat.ChatTool;
import com.mockinterviewer.ai.chat.ToolCall;
import com.mockinterviewer.common.AiResponseException;
import com.openai.core.JsonValue;
import com.openai.models.FunctionDefinition;
import com.openai.models.FunctionParameters;
import com.openai.models.chat.completions.ChatCompletionFunctionTool;
import com.openai.models.chat.completions.ChatCompletionMessageFunctionToolCall;
import com.openai.models.chat.completions.ChatCompletionTool;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.experimental.UtilityClass;

/** Translates tools between the vendor-neutral chat types and Chat Completions function tools. */
@UtilityClass
class OpenAiTools
{

    private static final ObjectMapper JSON = new ObjectMapper();

    static ChatCompletionTool toParam(ChatTool tool)
    {
        FunctionParameters.Builder parameters = FunctionParameters.builder();
        tool.inputSchema().forEach((key, value) -> parameters.putAdditionalProperty(key, JsonValue.from(value)));
        parameters.putAdditionalProperty("additionalProperties", JsonValue.from(false));
        return ChatCompletionTool.ofFunction(ChatCompletionFunctionTool.builder()
                .function(FunctionDefinition.builder()
                        .name(tool.name())
                        .description(tool.description())
                        .parameters(parameters.build())
                        .build())
                .build());
    }

    static ToolCall toCall(ChatCompletionMessageFunctionToolCall call)
    {
        Map<String, Object> args;
        try
        {
            String raw = call.function().arguments();
            args = raw == null || raw.isBlank() ? Map.of()
                    : JSON.readValue(raw, new TypeReference<LinkedHashMap<String, Object>>()
                    {
                    });
        }
        catch (Exception e)
        {
            throw new AiResponseException("The AI sent malformed tool arguments. Please try again.");
        }
        return new ToolCall(call.id(), call.function().name(), args == null ? Map.of() : args);
    }
}
