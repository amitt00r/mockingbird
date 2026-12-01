package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes the {@link AiProvider} built by the selected provider's settings block, which validates itself and fails
 * startup when it is incomplete.
 */
@Configuration
@Slf4j
public class AiProviderConfig {

    @Bean
    public AiProvider aiProvider(AiProperties props) {
        AiProviderSettings settings = props.selected();
        AiProvider provider = settings.createProvider();
        log.info("AI provider: {} (main model {}, efficiency model {})", provider.displayName(),
                settings.mainModel(), settings.efficiencyModel());
        return provider;
    }
}
