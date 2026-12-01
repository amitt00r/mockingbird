package com.mockinterviewer.ai.anthropic;

import com.anthropic.client.AnthropicClient;
import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatProvider;
import com.mockinterviewer.ai.chat.ChatTool;
import java.util.List;
import lombok.RequiredArgsConstructor;

/** Starts chats with Claude ({@link AnthropicChat}). */
@RequiredArgsConstructor
public class AnthropicChatProvider implements ChatProvider
{

    private final AnthropicClient client;
    private final AnthropicRequests requests;

    @Override
    public Chat newChat(AiAction action, String system, List<ChatTool> tools)
    {
        return new AnthropicChat(client, requests, action, system,
                tools.stream().map(AnthropicTools::toParam).toList());
    }
}
