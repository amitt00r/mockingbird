package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.ai.chat.ChatProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the selected vendor's providers from its settings block, which validates itself and fails startup when it
 * is incomplete, and exposes structured requests and chats as separate beans.
 */
@Configuration
@Slf4j
public class AiProviderConfig
{

    @Bean
    public AiProviders aiProviders(AiProperties props, AiUsageListener usageListener)
    {
        AiProviderSettings settings = props.selected();
        AiProviders providers = settings.createProviders(usageListener);
        log.info("AI provider: {} (main model {}, efficiency model {})", providers.structured().displayName(),
                settings.mainModel(), settings.efficiencyModel());
        return providers;
    }

    @Bean
    public AiProvider aiProvider(AiProviders providers)
    {
        return providers.structured();
    }

    @Bean
    public ChatProvider chatProvider(AiProviders providers)
    {
        return providers.chat();
    }
}
