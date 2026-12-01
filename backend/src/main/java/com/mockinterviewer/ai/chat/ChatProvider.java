package com.mockinterviewer.ai.chat;

import com.mockinterviewer.ai.AiAction;
import java.util.List;

/** Starts tool-using chats (Nikolai) with the configured AI vendor. One implementation per vendor. */
public interface ChatProvider
{

    /** A new in-memory chat whose every request is run as {@code action}, offering the model {@code tools}. */
    Chat newChat(AiAction action, String system, List<ChatTool> tools);
}
