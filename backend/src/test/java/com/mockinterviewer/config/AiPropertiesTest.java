package com.mockinterviewer.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiCall;
import com.mockinterviewer.ai.ModelTier;
import com.mockinterviewer.ai.ReasoningDepth;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Binds {@code app.ai.*} through Spring's real binder, the way application.yml is bound. */
class AiPropertiesTest {

    private static final AiCallSettings NO_OVERRIDES = new AiCallSettings(null);

    private static AiProperties bind(Map<String, String> props) {
        return new Binder(new MapConfigurationPropertySource(props))
                .bind("app.ai", AiProperties.class)
                .get();
    }

    @Test
    void providerSelectsTheAnthropicBlock() {
        AiProperties props = bind(Map.of(
                "app.ai.max-questions", "5",
                "app.ai.provider", "anthropic",
                "app.ai.anthropic.api-key", "sk-ant",
                "app.ai.anthropic.quick-timeout-seconds", "45",
                "app.ai.openai.api-key", "sk-openai"));

        assertThat(props.maxQuestions()).isEqualTo(5);
        assertThat(props.selected()).isEqualTo(anthropic("sk-ant", 45));
    }

    private static AiProviderSettings.Anthropic anthropic(String key, Integer quickTimeoutSeconds) {
        return new AiProviderSettings.Anthropic(key, null, null, null, quickTimeoutSeconds, null, null);
    }

    private static AiProviderSettings.OpenAi openAi(String key, String baseUrl, String organization) {
        return new AiProviderSettings.OpenAi(key, baseUrl, organization, null, null, null, null, null);
    }

    @Test
    void eachTierAndDepthResolvesToItsConfiguredModelAndTimeout() {
        AiProperties props = bind(Map.of(
                "app.ai.anthropic.main-model", "claude-opus-5-5",
                "app.ai.anthropic.quick-timeout-seconds", "30",
                "app.ai.anthropic.max-retries", "0"));
        AiProviderSettings s = props.selected();

        assertThat(s.model(ModelTier.MAIN)).isEqualTo("claude-opus-5-5");
        assertThat(s.model(ModelTier.EFFICIENCY)).isEqualTo(AiProviderSettings.Anthropic.DEFAULT_EFFICIENCY_MODEL);
        assertThat(s.timeout(ReasoningDepth.QUICK)).isEqualTo(Duration.ofSeconds(30));
        assertThat(s.timeout(ReasoningDepth.THOROUGH))
                .isEqualTo(Duration.ofSeconds(AiProviderSettings.DEFAULT_THOROUGH_TIMEOUT_SECONDS));
        assertThat(s.maxRetries()).isZero();
    }

    @Test
    void callsRunOnTheirDefaultsUnlessOverridden() {
        AiCallSettings calls = bind(Map.of(
                "app.ai.calls.evaluate-answer.model-tier", "efficiency",
                "app.ai.calls.evaluate-answer.reasoning-depth", "thorough",
                "app.ai.calls.choose-panel.model-tier", "main")).callSettings();

        assertThat(calls.modelTier(AiCall.EVALUATE_ANSWER)).isEqualTo(ModelTier.EFFICIENCY);
        assertThat(calls.reasoningDepth(AiCall.EVALUATE_ANSWER)).isEqualTo(ReasoningDepth.THOROUGH);
        assertThat(calls.modelTier(AiCall.CHOOSE_PANEL)).isEqualTo(ModelTier.MAIN);
        assertThat(calls.reasoningDepth(AiCall.CHOOSE_PANEL)).as("not overridden").isEqualTo(ReasoningDepth.QUICK);
        assertThat(calls.modelTier(AiCall.PLAN_QUESTIONS)).isEqualTo(AiCall.PLAN_QUESTIONS.defaultModelTier());
        assertThat(calls.reasoningDepth(AiCall.PLAN_QUESTIONS))
                .isEqualTo(AiCall.PLAN_QUESTIONS.defaultReasoningDepth());
        assertThat(calls.toString()).contains("EVALUATE_ANSWER efficiency/thorough", "CHOOSE_PANEL main/quick");
    }

    @Test
    void unknownCallsAndValuesFailAtStartup() {
        assertThatThrownBy(() -> bind(Map.of("app.ai.calls.write-poems.model-tier", "main")))
                .isInstanceOf(BindException.class);
        assertThatThrownBy(() -> bind(Map.of("app.ai.calls.evaluate-answer.reasoning-depth", "deep")))
                .isInstanceOf(BindException.class);
    }

    @Test
    void openAiEfficiencyModelDefaultsToItsMainModel() {
        AiProperties props = bind(Map.of("app.ai.provider", "openai", "app.ai.openai.main-model", "gpt-x",
                "app.ai.openai.max-retries", "-1"));
        AiProviderSettings s = props.selected();

        assertThat(s.efficiencyModel()).isEqualTo("gpt-x");
        assertThat(s.model(ModelTier.EFFICIENCY)).isEqualTo("gpt-x");
        assertThat(s.maxRetries()).isEqualTo(AiProviderSettings.DEFAULT_MAX_RETRIES);
        assertThat(s.timeout(ReasoningDepth.QUICK))
                .isEqualTo(Duration.ofSeconds(AiProviderSettings.DEFAULT_QUICK_TIMEOUT_SECONDS));
    }

    /** With no overrides, every call resolves to a model, a timeout and an effort both providers accept. */
    @Test
    void everyCallResolvesToAModelTimeoutAndEffort() {
        AiProviderSettings s = anthropic("k", null);
        AiCallSettings calls = new AiCallSettings(null);
        for (AiCall call : AiCall.values()) {
            assertThat(s.model(calls.modelTier(call))).as(call.name()).isNotBlank();
            assertThat(s.timeout(calls.reasoningDepth(call))).as(call.name()).isPositive();
            assertThat(call.maxReplyTokens()).as(call.name()).isBetween(1L, 16_000L);
            assertThat(calls.reasoningDepth(call).effort()).as(call.name()).isIn("low", "medium");
        }
    }

    @Test
    void providerSelectsTheOpenAiBlockWithItsOwnKeys() {
        AiProperties props = bind(Map.of(
                "app.ai.provider", "openai",
                "app.ai.openai.organization", "org-1",
                "app.ai.openai.base-url", "http://localhost:11434/v1",
                "app.ai.openai.main-model", ""));

        assertThat(props.selected()).isInstanceOfSatisfying(AiProviderSettings.OpenAi.class, s -> {
            assertThat(s.organization()).isEqualTo("org-1");
            assertThat(s.baseUrl()).isEqualTo("http://localhost:11434/v1");
            assertThat(s.mainModel()).isEqualTo(AiProviderSettings.OpenAi.DEFAULT_MAIN_MODEL);
        });
    }

    @Test
    void missingProviderAndBlocksDefaultToAnthropic() {
        AiProperties props = bind(Map.of("app.ai.max-questions", "5"));

        assertThat(props.selected()).isEqualTo(anthropic(null, null));
        assertThat(props.maxTokensPerInterview()).isEqualTo(5_000_000);
    }

    @Test
    void unknownProviderFailsAtStartup() {
        assertThatThrownBy(() -> bind(Map.of("app.ai.provider", "gemini")))
                .isInstanceOf(BindException.class);
    }

    @Test
    void eachProviderFailsFastWithItsOwnMessageWhenTheKeyIsMissing() {
        assumeTrue(System.getenv("ANTHROPIC_API_KEY") == null, "ANTHROPIC_API_KEY is set in this environment");
        assumeTrue(System.getenv("OPENAI_API_KEY") == null, "OPENAI_API_KEY is set in this environment");

        assertThatThrownBy(() -> anthropic(null, null).createProvider(NO_OVERRIDES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY").hasMessageContaining("app.ai.anthropic.api-key");
        assertThatThrownBy(() -> openAi("", null, null).createProvider(NO_OVERRIDES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OPENAI_API_KEY").hasMessageContaining("app.ai.openai.api-key");
    }

    @Test
    void eachProviderBuildsItsOwnImplementation() {
        AiProvider anthropic = anthropic("k", null).createProvider(NO_OVERRIDES);
        AiProvider openai = openAi("k", "http://localhost:1/v1", "org").createProvider(NO_OVERRIDES);

        assertThat(anthropic.displayName()).isEqualTo("Claude");
        assertThat(openai.displayName()).isEqualTo("OpenAI");
    }
}
