package com.mockinterviewer.ai.chat;

import com.mockinterviewer.ai.TokenUsage;
import java.util.List;

/**
 * One model response in a chat: either tool calls to run (then {@link Chat#addToolResults} and send again) or the
 * final reply text. {@code refused} means the model declined.
 */
public record ChatStep(String text, List<ToolCall> toolCalls, boolean refused, TokenUsage usage)
{

    public boolean wantsTools()
    {
        return !toolCalls.isEmpty();
    }
}
