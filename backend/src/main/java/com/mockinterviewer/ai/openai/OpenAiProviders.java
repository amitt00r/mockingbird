package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.config.AiProviderSettings;
import com.mockinterviewer.config.AiProviders;
import com.openai.client.OpenAIClient;
import lombok.experimental.UtilityClass;

/** Builds OpenAI's structured and chat providers around one client. */
@UtilityClass
public class OpenAiProviders
{

    public static AiProviders create(OpenAIClient client, AiProviderSettings settings,
            AiUsageListener usageListener)
    {
        OpenAiRequests requests = new OpenAiRequests(settings, usageListener);
        return new AiProviders(new OpenAiProvider(client, requests), new OpenAiChatProvider(client, requests));
    }
}
