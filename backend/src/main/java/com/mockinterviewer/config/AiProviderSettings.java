package com.mockinterviewer.config;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.mockinterviewer.ai.AiCall;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.ReasoningDepth;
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
 * <p>Two models ({@link com.mockinterviewer.ai.ModelTier}): {@code main-model} answers everything the interview's
 * quality depends on, {@code efficiency-model} the routine calls (the panel choice, Nikolai). Each
 * {@link ReasoningDepth} has its own effort and timeout: {@code quick-effort}/{@code quick-timeout-seconds} and
 * {@code thorough-effort}/{@code thorough-timeout-seconds}. Timeouts are per attempt, and the SDK retries a failed
 * request (429, 5xx, connection errors, timeouts) up to {@code max-retries} times, so the longest a call can take is
 * timeout × (max-retries + 1); interview calls run inside a DB transaction, so this bounds how long one is held.
 */
public sealed interface AiProviderSettings {

    int DEFAULT_QUICK_TIMEOUT_SECONDS = 90;
    /** A coding problem write-up can be 16k tokens of output; this leaves room for that at ordinary speeds. */
    int DEFAULT_THOROUGH_TIMEOUT_SECONDS = 300;
    int DEFAULT_MAX_RETRIES = 2;

    /** API key; when blank the provider falls back to its SDK's own environment variable. */
    String apiKey();

    /** API base URL; blank uses the provider's public endpoint. */
    String baseUrl();

    /** The model for {@link com.mockinterviewer.ai.ModelTier#MAIN} calls. */
    String mainModel();

    /** The model for {@link com.mockinterviewer.ai.ModelTier#EFFICIENCY} calls. */
    String efficiencyModel();

    /** Effort for {@link ReasoningDepth#QUICK} calls; blank sends none. */
    String quickEffort();

    /** Effort for {@link ReasoningDepth#THOROUGH} calls; blank sends none. */
    String thoroughEffort();

    Integer quickTimeoutSeconds();

    Integer thoroughTimeoutSeconds();

    Integer maxRetries();

    /** The model that answers {@code call}. */
    default String model(AiCall call) {
        return switch (call.modelTier()) {
            case MAIN -> mainModel();
            case EFFICIENCY -> efficiencyModel();
        };
    }

    /** The effort to send for {@code call}, or null to send none. */
    default String effort(AiCall call) {
        String value = switch (call.reasoningDepth()) {
            case QUICK -> quickEffort();
            case THOROUGH -> thoroughEffort();
        };
        return isBlank(value) ? null : value;
    }

    /** How long one attempt of a {@code call} request may take. */
    default Duration timeout(AiCall call) {
        return Duration.ofSeconds(switch (call.reasoningDepth()) {
            case QUICK -> quickTimeoutSeconds();
            case THOROUGH -> thoroughTimeoutSeconds();
        });
    }

    /**
     * Validates these settings and builds the provider.
     *
     * @throws IllegalStateException when a required value (such as the API key) is missing, so the app fails at
     *                               startup with a message saying what to set
     */
    AiProvider createProvider();

    /**
     * Claude via the Anthropic API. Efforts: low, medium, high, max. The efficiency model defaults to Claude Haiku;
     * set {@code efficiency-model} to the main model to keep everything on one.
     */
    record Anthropic(String apiKey, String baseUrl, String mainModel, String efficiencyModel, String quickEffort,
            String thoroughEffort, Integer quickTimeoutSeconds, Integer thoroughTimeoutSeconds, Integer maxRetries)
            implements AiProviderSettings {

        public static final String DEFAULT_MAIN_MODEL = "claude-sonnet-5-5";
        public static final String DEFAULT_EFFICIENCY_MODEL = "claude-haiku-5-5";
        private static final String KEY_VARIABLE = "ANTHROPIC_API_KEY";

        public Anthropic {
            mainModel = orDefault(mainModel, DEFAULT_MAIN_MODEL);
            efficiencyModel = orDefault(efficiencyModel, DEFAULT_EFFICIENCY_MODEL);
            quickTimeoutSeconds = positiveOr(quickTimeoutSeconds, DEFAULT_QUICK_TIMEOUT_SECONDS);
            thoroughTimeoutSeconds = positiveOr(thoroughTimeoutSeconds, DEFAULT_THOROUGH_TIMEOUT_SECONDS);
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
     * {@code OPENAI_ORG_ID}). {@code efficiency-model} defaults to {@code main-model}.
     */
    record OpenAi(String apiKey, String baseUrl, String organization, String mainModel, String efficiencyModel,
            String quickEffort, String thoroughEffort, Integer quickTimeoutSeconds, Integer thoroughTimeoutSeconds,
            Integer maxRetries) implements AiProviderSettings {

        public static final String DEFAULT_MAIN_MODEL = "gpt-5.1";
        private static final String KEY_VARIABLE = "OPENAI_API_KEY";

        public OpenAi {
            mainModel = orDefault(mainModel, DEFAULT_MAIN_MODEL);
            efficiencyModel = orDefault(efficiencyModel, mainModel);
            quickTimeoutSeconds = positiveOr(quickTimeoutSeconds, DEFAULT_QUICK_TIMEOUT_SECONDS);
            thoroughTimeoutSeconds = positiveOr(thoroughTimeoutSeconds, DEFAULT_THOROUGH_TIMEOUT_SECONDS);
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
