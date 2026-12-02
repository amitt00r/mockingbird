package com.mockinterviewer.ai.anthropic;

import com.anthropic.client.AnthropicClient;
import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.config.AiProviderSettings;
import com.mockinterviewer.config.AiProviders;
import lombok.experimental.UtilityClass;

/** Builds Claude's structured and chat providers around one client. */
@UtilityClass
public class AnthropicProviders
{

    public static AiProviders create(AnthropicClient client, AiProviderSettings settings,
            AiUsageListener usageListener)
    {
        AnthropicRequests requests = new AnthropicRequests(settings, usageListener);
        return new AiProviders(new AnthropicProvider(client, requests), new AnthropicChatProvider(client, requests));
    }
}
