package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.chat.ChatProvider;

/** The selected vendor's two providers, sharing one SDK client: structured requests and chats. */
public record AiProviders(AiProvider structured, ChatProvider chat)
{
}
