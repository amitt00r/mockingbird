package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiCall;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the AI-backed interview engine, bound from {@code app.ai.*}.
 *
 * @param provider      which provider runs interviews and Nikolai ({@code anthropic} or {@code openai})
 * @param maxQuestions  default main (non follow-up) questions per standard interview; the start form can choose 1-10
 * @param maxFollowUps  follow-ups allowed on a single main question
 * @param panelSize     interviewers assigned to a panel interview
 * @param maxTokensPerInterview a runaway backstop, not a budget: once an interview's AI calls have sent and received
 *                      this many tokens (cached input included), the next answer ends it with the final evaluation;
 *                      0 turns it off
 * @param calls         {@code app.ai.calls.<call>.*}: per-call overrides of the model tier and reasoning depth
 *                      (see {@link AiCallSettings}); calls not listed keep their defaults
 * @param anthropic     {@code app.ai.anthropic.*}, used when {@code provider} is {@code anthropic}
 * @param openai        {@code app.ai.openai.*}, used when {@code provider} is {@code openai}
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        @DefaultValue("anthropic") Provider provider,
        int maxQuestions,
        int maxFollowUps,
        int panelSize,
        @DefaultValue("5000000") long maxTokensPerInterview,
        Map<AiCall, AiCallSettings.CallOverride> calls,
        @DefaultValue AiProviderSettings.Anthropic anthropic,
        @DefaultValue AiProviderSettings.OpenAi openai) {

    public enum Provider {
        ANTHROPIC,
        OPENAI
    }

    /** How each AI call is run: the overrides in {@code calls} over each call's defaults. */
    public AiCallSettings callSettings() {
        return new AiCallSettings(calls);
    }

    /** The settings block of the selected provider. */
    public AiProviderSettings selected() {
        return switch (provider) {
            case ANTHROPIC -> anthropic;
            case OPENAI -> openai;
        };
    }
}
