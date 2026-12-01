package com.mockinterviewer.ai.chat;

import java.util.Map;

/** A tool call the model made; {@code arguments} is the parsed JSON input. */
public record ToolCall(String id, String name, Map<String, Object> arguments)
{
}
