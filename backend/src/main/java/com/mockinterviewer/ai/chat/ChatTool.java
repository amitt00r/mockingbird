package com.mockinterviewer.ai.chat;

import java.util.Map;

/** A tool the chat model may call; {@code inputSchema} is a JSON Schema object. */
public record ChatTool(String name, String description, Map<String, Object> inputSchema) {
}
