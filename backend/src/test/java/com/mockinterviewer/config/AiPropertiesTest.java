package com.mockinterviewer.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiAction;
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

    private static final AiActionSettings NO_OVERRIDES = new AiActionSettings(null);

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
    void actionsRunOnTheirDefaultsUnlessOverridden() {
        AiActionSettings actions = bind(Map.of(
                "app.ai.actions.evaluate-answer.model-tier", "efficiency",
                "app.ai.actions.evaluate-answer.reasoning-depth", "thorough",
                "app.ai.actions.choose-panel.model-tier", "main")).actionSettings();

        assertThat(actions.modelTier(AiAction.EVALUATE_ANSWER)).isEqualTo(ModelTier.EFFICIENCY);
        assertThat(actions.reasoningDepth(AiAction.EVALUATE_ANSWER)).isEqualTo(ReasoningDepth.THOROUGH);
        assertThat(actions.modelTier(AiAction.CHOOSE_PANEL)).isEqualTo(ModelTier.MAIN);
        assertThat(actions.reasoningDepth(AiAction.CHOOSE_PANEL)).as("not overridden").isEqualTo(ReasoningDepth.QUICK);
        assertThat(actions.modelTier(AiAction.PLAN_QUESTIONS)).isEqualTo(AiAction.PLAN_QUESTIONS.getDefaultModelTier());
        assertThat(actions.reasoningDepth(AiAction.PLAN_QUESTIONS))
                .isEqualTo(AiAction.PLAN_QUESTIONS.getDefaultReasoningDepth());
        assertThat(actions.describe()).contains("EVALUATE_ANSWER efficiency/thorough", "CHOOSE_PANEL main/quick");
    }

    @Test
    void unknownActionsAndValuesFailAtStartup() {
        assertThatThrownBy(() -> bind(Map.of("app.ai.actions.write-poems.model-tier", "main")))
                .isInstanceOf(BindException.class);
        assertThatThrownBy(() -> bind(Map.of("app.ai.actions.evaluate-answer.reasoning-depth", "deep")))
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

    /** With no overrides, every action resolves to a model, a timeout and an effort both providers accept. */
    @Test
    void everyActionResolvesToAModelTimeoutAndEffort() {
        AiProviderSettings s = anthropic("k", null);
        AiActionSettings actions = new AiActionSettings(null);
        for (AiAction action : AiAction.values()) {
            assertThat(s.model(actions.modelTier(action))).as(action.name()).isNotBlank();
            assertThat(s.timeout(actions.reasoningDepth(action))).as(action.name()).isPositive();
            assertThat(action.getMaxReplyTokens()).as(action.name()).isBetween(1L, 16_000L);
            assertThat(actions.reasoningDepth(action).getEffort()).as(action.name()).isIn("low", "medium");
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
