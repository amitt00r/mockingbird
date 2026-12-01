package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatProvider;
import com.mockinterviewer.ai.chat.ChatTool;
import com.openai.client.OpenAIClient;
import java.util.List;
import lombok.RequiredArgsConstructor;

/** Starts chats with OpenAI ({@link OpenAiChat}). */
@RequiredArgsConstructor
public class OpenAiChatProvider implements ChatProvider
{

    private final OpenAIClient client;
    private final OpenAiRequests requests;

    @Override
    public Chat newChat(AiAction action, String system, List<ChatTool> tools)
    {
        return new OpenAiChat(client, requests, action, system, tools.stream().map(OpenAiTools::toParam).toList());
    }
}
