package com.mockinterviewer.ai.anthropic;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolUseBlock;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mockinterviewer.ai.chat.ChatTool;
import com.mockinterviewer.ai.chat.ToolCall;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;

/** Translates tools between the vendor-neutral chat types and the Messages API. */
@UtilityClass
class AnthropicTools
{

    static Tool toParam(ChatTool tool)
    {
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) tool.inputSchema().get("properties");
        @SuppressWarnings("unchecked")
        List<String> required = (List<String>) tool.inputSchema().get("required");
        var props = Tool.InputSchema.Properties.builder();
        if (properties != null)
        {
            properties.forEach((name, schema) -> props.putAdditionalProperty(name, JsonValue.from(schema)));
        }
        return Tool.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(Tool.InputSchema.builder()
                        .properties(props.build())
                        .required(required == null ? List.of() : required)
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }

    static ToolCall toCall(ToolUseBlock call)
    {
        Map<String, Object> args = call._input().convert(new TypeReference<LinkedHashMap<String, Object>>()
        {
        });
        return new ToolCall(call.id(), call.name(), args == null ? Map.of() : args);
    }
}
