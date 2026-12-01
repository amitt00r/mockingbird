package com.mockinterviewer.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiCall;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Binds {@code app.ai.*} through Spring's real binder, the way application.yml is bound. */
class AiPropertiesTest {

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
                "app.ai.anthropic.quick-effort", "low",
                "app.ai.openai.api-key", "sk-openai"));

        assertThat(props.maxQuestions()).isEqualTo(5);
        assertThat(props.selected()).isEqualTo(anthropic("sk-ant", null, "low", null));
    }

    private static AiProviderSettings.Anthropic anthropic(String key, String mainModel, String quickEffort,
            String thoroughEffort) {
        return new AiProviderSettings.Anthropic(key, null, mainModel, null, quickEffort, thoroughEffort, null, null,
                null);
    }

    private static AiProviderSettings.OpenAi openAi(String key, String baseUrl, String organization) {
        return new AiProviderSettings.OpenAi(key, baseUrl, organization, null, null, null, null, null, null, null);
    }

    @Test
    void eachCallRunsOnItsTiersModelAndItsDepthsEffortAndTimeout() {
        AiProperties props = bind(Map.of(
                "app.ai.anthropic.main-model", "claude-opus-5-5",
                "app.ai.anthropic.quick-effort", "low",
                "app.ai.anthropic.thorough-effort", " ",
                "app.ai.anthropic.quick-timeout-seconds", "30",
                "app.ai.anthropic.max-retries", "0"));
        AiProviderSettings s = props.selected();

        assertThat(s.model(AiCall.EVALUATE_ANSWER)).isEqualTo("claude-opus-5-5");
        assertThat(s.model(AiCall.WRITE_CODING_PROBLEMS)).isEqualTo("claude-opus-5-5");
        assertThat(s.model(AiCall.CHOOSE_PANEL)).isEqualTo(AiProviderSettings.Anthropic.DEFAULT_EFFICIENCY_MODEL);
        assertThat(s.model(AiCall.ASSISTANT_CHAT)).isEqualTo(AiProviderSettings.Anthropic.DEFAULT_EFFICIENCY_MODEL);
        assertThat(s.effort(AiCall.EVALUATE_ANSWER)).isEqualTo("low");
        assertThat(s.effort(AiCall.EVALUATE_INTERVIEW)).as("blank sends none").isNull();
        assertThat(s.timeout(AiCall.EVALUATE_ANSWER)).isEqualTo(Duration.ofSeconds(30));
        assertThat(s.timeout(AiCall.PLAN_QUESTIONS))
                .isEqualTo(Duration.ofSeconds(AiProviderSettings.DEFAULT_THOROUGH_TIMEOUT_SECONDS));
        assertThat(s.maxRetries()).isZero();
    }

    @Test
    void openAiEfficiencyModelDefaultsToItsMainModel() {
        AiProperties props = bind(Map.of("app.ai.provider", "openai", "app.ai.openai.main-model", "gpt-x",
                "app.ai.openai.max-retries", "-1"));
        AiProviderSettings s = props.selected();

        assertThat(s.efficiencyModel()).isEqualTo("gpt-x");
        assertThat(s.model(AiCall.CHOOSE_PANEL)).isEqualTo("gpt-x");
        assertThat(s.maxRetries()).isEqualTo(AiProviderSettings.DEFAULT_MAX_RETRIES);
        assertThat(s.timeout(AiCall.ASSISTANT_CHAT))
                .isEqualTo(Duration.ofSeconds(AiProviderSettings.DEFAULT_QUICK_TIMEOUT_SECONDS));
    }

    /** Every call has a model tier and a reasoning depth the settings can resolve. */
    @Test
    void everyCallResolvesToAModelEffortAndTimeout() {
        AiProviderSettings s = anthropic("k", null, "low", "medium");
        for (AiCall call : AiCall.values()) {
            assertThat(s.model(call)).as(call.name()).isNotBlank();
            assertThat(s.effort(call)).as(call.name()).isIn("low", "medium");
            assertThat(s.timeout(call)).as(call.name()).isPositive();
            assertThat(call.maxReplyTokens()).as(call.name()).isBetween(1L, 16_000L);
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

        assertThat(props.selected()).isEqualTo(anthropic(null, null, null, null));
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

        assertThatThrownBy(() -> anthropic(null, null, null, null).createProvider())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY").hasMessageContaining("app.ai.anthropic.api-key");
        assertThatThrownBy(() -> openAi("", null, null).createProvider())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OPENAI_API_KEY").hasMessageContaining("app.ai.openai.api-key");
    }

    @Test
    void eachProviderBuildsItsOwnImplementation() {
        AiProvider anthropic = anthropic("k", null, null, null).createProvider();
        AiProvider openai = openAi("k", "http://localhost:1/v1", "org").createProvider();

        assertThat(anthropic.displayName()).isEqualTo("Claude");
        assertThat(openai.displayName()).isEqualTo("OpenAI");
    }
}
