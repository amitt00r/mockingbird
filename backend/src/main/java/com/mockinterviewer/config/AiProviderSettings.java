package com.mockinterviewer.config;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiProvider.Effort;
import com.mockinterviewer.ai.AiTask;
import com.mockinterviewer.ai.anthropic.AnthropicProvider;
import com.mockinterviewer.ai.openai.OpenAiProvider;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import java.time.Duration;

/**
 * One AI provider's settings: {@link Anthropic} is bound from {@code app.ai.anthropic.*} and {@link OpenAi} from
 * {@code app.ai.openai.*}; {@code app.ai.provider} selects which one is used (see {@link AiProperties}). Each is
 * self-contained: it holds only the values its provider understands, fills in its own defaults, validates them and
 * builds its own {@link AiProvider}, failing startup with its own message when something required is missing.
 * Blank values count as unset.
 *
 * <p>Three models: {@code model} runs everything that is the product (planning, turns, evaluation, study guides,
 * problem write-ups); {@code panel-model} picks the panel from a roster and {@code assistant-model} runs Nikolai, both
 * routine enough for a lighter model. Timeouts are per request ({@code turn-timeout-seconds} for {@link Effort#TURN}
 * tasks, {@code final-timeout-seconds} for {@link Effort#FINAL}) and the SDK retries a failed request (429, 5xx,
 * connection errors, timeouts) up to {@code max-retries} times, so the longest a call can take is
 * timeout × (max-retries + 1); interview calls run inside a DB transaction, so this bounds how long one is held.
 */
public sealed interface AiProviderSettings {

    int DEFAULT_TURN_TIMEOUT_SECONDS = 90;
    /** A catalog write-up can be 16k tokens of output; this leaves room for that at ordinary speeds. */
    int DEFAULT_FINAL_TIMEOUT_SECONDS = 300;
    int DEFAULT_MAX_RETRIES = 2;

    /** API key; when blank the provider falls back to its SDK's own environment variable. */
    String apiKey();

    /** API base URL; blank uses the provider's public endpoint. */
    String baseUrl();

    String model();

    /** Model for choosing the panel ({@link AiTask#PANEL}). */
    String panelModel();

    /** Model for Nikolai ({@link AiTask#ASSISTANT}). */
    String assistantModel();

    Integer turnTimeoutSeconds();

    Integer finalTimeoutSeconds();

    Integer maxRetries();

    /** Effort for per-answer calls and Nikolai (latency sensitive); blank sends none. */
    String turnEffort();

    /** Effort for planning, the final evaluation and study guides; blank sends none. */
    String finalEffort();

    /** The model {@code task} runs on. */
    default String model(AiTask task) {
        return switch (task.modelRole()) {
            case MAIN -> model();
            case PANEL -> panelModel();
            case ASSISTANT -> assistantModel();
        };
    }

    /** The configured effort for {@code task}, or null to send none. */
    default String effort(AiTask task) {
        String value = task.effort() == Effort.TURN ? turnEffort() : finalEffort();
        return isBlank(value) ? null : value;
    }

    /** How long one attempt of a {@code task} request may take. */
    default Duration timeout(AiTask task) {
        return Duration.ofSeconds(task.effort() == Effort.TURN ? turnTimeoutSeconds() : finalTimeoutSeconds());
    }

    /**
     * Validates these settings and builds the provider.
     *
     * @throws IllegalStateException when a required value (such as the API key) is missing, so the app fails at
     *                               startup with a message saying what to set
     */
    AiProvider createProvider();

    /**
     * Claude via the Anthropic API. Efforts: low, medium, high, max. The panel and Nikolai default to Claude Haiku;
     * set {@code panel-model}/{@code assistant-model} to the main model to keep everything on one.
     */
    record Anthropic(String apiKey, String baseUrl, String model, String panelModel, String assistantModel,
            String turnEffort, String finalEffort, Integer turnTimeoutSeconds, Integer finalTimeoutSeconds,
            Integer maxRetries) implements AiProviderSettings {

        public static final String DEFAULT_MODEL = "claude-sonnet-5-5";
        public static final String DEFAULT_LIGHT_MODEL = "claude-haiku-5-5";
        private static final String KEY_VARIABLE = "ANTHROPIC_API_KEY";

        public Anthropic {
            model = orDefault(model, DEFAULT_MODEL);
            panelModel = orDefault(panelModel, DEFAULT_LIGHT_MODEL);
            assistantModel = orDefault(assistantModel, DEFAULT_LIGHT_MODEL);
            turnTimeoutSeconds = positiveOr(turnTimeoutSeconds, DEFAULT_TURN_TIMEOUT_SECONDS);
            finalTimeoutSeconds = positiveOr(finalTimeoutSeconds, DEFAULT_FINAL_TIMEOUT_SECONDS);
            maxRetries = maxRetries == null || maxRetries < 0 ? DEFAULT_MAX_RETRIES : maxRetries;
        }

        @Override
        public AiProvider createProvider() {
            if (isBlank(apiKey) && isBlank(System.getenv(KEY_VARIABLE))) {
                throw new IllegalStateException("The Anthropic AI provider needs an API key: set " + KEY_VARIABLE
                        + " (or app.ai.anthropic.api-key). Get one at https://console.anthropic.com/.");
            }
            AnthropicOkHttpClient.Builder client = AnthropicOkHttpClient.builder().fromEnv().maxRetries(maxRetries);
            if (!isBlank(apiKey)) {
                client.apiKey(apiKey);
            }
            if (!isBlank(baseUrl)) {
                client.baseUrl(baseUrl);
            }
            return new AnthropicProvider(client.build(), this);
        }
    }

    /**
     * OpenAI, or any OpenAI-compatible server via {@code base-url}. Efforts are sent as {@code reasoning_effort};
     * leave them blank for models that don't reason. {@code organization} is optional (the SDK also reads
     * {@code OPENAI_ORG_ID}). {@code panel-model} and {@code assistant-model} default to {@code model}.
     */
    record OpenAi(String apiKey, String baseUrl, String organization, String model, String panelModel,
            String assistantModel, String turnEffort, String finalEffort, Integer turnTimeoutSeconds,
            Integer finalTimeoutSeconds, Integer maxRetries) implements AiProviderSettings {

        public static final String DEFAULT_MODEL = "gpt-5.1";
        private static final String KEY_VARIABLE = "OPENAI_API_KEY";

        public OpenAi {
            model = orDefault(model, DEFAULT_MODEL);
            panelModel = orDefault(panelModel, model);
            assistantModel = orDefault(assistantModel, model);
            turnTimeoutSeconds = positiveOr(turnTimeoutSeconds, DEFAULT_TURN_TIMEOUT_SECONDS);
            finalTimeoutSeconds = positiveOr(finalTimeoutSeconds, DEFAULT_FINAL_TIMEOUT_SECONDS);
            maxRetries = maxRetries == null || maxRetries < 0 ? DEFAULT_MAX_RETRIES : maxRetries;
        }

        @Override
        public AiProvider createProvider() {
            if (isBlank(apiKey) && isBlank(System.getenv(KEY_VARIABLE))) {
                throw new IllegalStateException("The OpenAI AI provider needs an API key: set " + KEY_VARIABLE
                        + " (or app.ai.openai.api-key). OpenAI-compatible servers that don't check keys "
                        + "still need a placeholder value.");
            }
            OpenAIOkHttpClient.Builder client = OpenAIOkHttpClient.builder().fromEnv().maxRetries(maxRetries);
            if (!isBlank(apiKey)) {
                client.apiKey(apiKey);
            }
            if (!isBlank(baseUrl)) {
                client.baseUrl(baseUrl);
            }
            if (!isBlank(organization)) {
                client.organization(organization);
            }
            return new OpenAiProvider(client.build(), this);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static int positiveOr(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static String orDefault(String value, String fallback) {
        return isBlank(value) ? fallback : value;
    }
}
