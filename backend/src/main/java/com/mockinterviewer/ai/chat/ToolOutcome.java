package com.mockinterviewer.ai.chat;

/** The result of running a tool call, sent back to the model. */
public record ToolOutcome(String toolCallId, String text, boolean error)
{
}
