package com.mockinterviewer.config;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.ai.ModelTier;
import com.mockinterviewer.ai.ReasoningDepth;
import com.mockinterviewer.ai.anthropic.AnthropicProviders;
import com.mockinterviewer.ai.openai.OpenAiProviders;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import java.time.Duration;

/**
 * One AI provider's settings: {@link Anthropic} is bound from {@code app.ai.anthropic.*} and {@link OpenAi} from
 * {@code app.ai.openai.*}; {@code app.ai.provider} selects which one is used (see {@link AiProperties}). Each is
 * self-contained: it holds only the values its provider understands, fills in its own defaults, validates them and
 * builds its own providers ({@link AiProviders}), failing startup with its own message when something required is missing.
 * Blank values count as unset.
 *
 * <p>Two models ({@link ModelTier}): {@code main-model} answers everything the interview's quality depends on,
 * {@code efficiency-model} the routine actions (the panel choice, listing resume terms for dictation); each
 * {@link com.mockinterviewer.ai.AiAction} fixes its tier in code. Effort is not configured here: each
 * {@link ReasoningDepth} fixes its own. Each depth has its own timeout, {@code quick-timeout-seconds} and {@code thorough-timeout-seconds}. Timeouts
 * are per attempt, and the SDK retries a failed request (429, 5xx, connection errors, timeouts) up to
 * {@code max-retries} times, so the longest a call can take is timeout × (max-retries + 1); interview calls run inside
 * a DB transaction, so this bounds how long one is held.
 */
public sealed interface AiProviderSettings
{

    int DEFAULT_QUICK_TIMEOUT_SECONDS = 90;
    /** A coding problem write-up can be 16k tokens of output; this leaves room for that at ordinary speeds. */
    int DEFAULT_THOROUGH_TIMEOUT_SECONDS = 300;
    int DEFAULT_MAX_RETRIES = 2;

    /** API key; when blank the provider falls back to its SDK's own environment variable. */
    String apiKey();

    /** API base URL; blank uses the provider's public endpoint. */
    String baseUrl();

    /** The model for {@link ModelTier#MAIN} calls. */
    String mainModel();

    /** The model for {@link ModelTier#EFFICIENCY} calls. */
    String efficiencyModel();

    Integer quickTimeoutSeconds();

    Integer thoroughTimeoutSeconds();

    Integer maxRetries();

    /** The model configured for {@code tier}. */
    default String model(ModelTier tier)
    {
        return switch (tier)
        {
            case MAIN -> mainModel();
            case EFFICIENCY -> efficiencyModel();
        };
    }

    /** How long one attempt of a request at {@code depth} may take. */
    default Duration timeout(ReasoningDepth depth)
    {
        return Duration.ofSeconds(switch (depth)
        {
            case QUICK -> quickTimeoutSeconds();
            case THOROUGH -> thoroughTimeoutSeconds();
        });
    }

    /**
     * Validates these settings and builds the vendor's providers, sharing one SDK client.
     *
     * @throws IllegalStateException when a required value (such as the API key) is missing, so the app fails at
     *                               startup with a message saying what to set
     */
    /** Builds the providers; every response's token usage goes to {@code usageListener}. */
    AiProviders createProviders(AiUsageListener usageListener);

    /** The providers without usage reporting (tests). */
    default AiProviders createProviders()
    {
        return createProviders(AiUsageListener.NONE);
    }

    /**
     * Claude via the Anthropic API. The main model defaults to Claude Sonnet, the efficiency model to Claude Haiku;
     * set {@code efficiency-model} to the main model to keep everything on one.
     */
    record Anthropic(String apiKey, String baseUrl, String mainModel, String efficiencyModel,
            Integer quickTimeoutSeconds, Integer thoroughTimeoutSeconds, Integer maxRetries)
            implements AiProviderSettings
    {

        public static final String DEFAULT_MAIN_MODEL = "claude-sonnet-5-6";
        public static final String DEFAULT_EFFICIENCY_MODEL = "claude-haiku-5-5";
        public static final String KEY_VARIABLE = "ANTHROPIC_API_KEY";

        public Anthropic
        {
            mainModel = orDefault(mainModel, DEFAULT_MAIN_MODEL);
            efficiencyModel = orDefault(efficiencyModel, DEFAULT_EFFICIENCY_MODEL);
            quickTimeoutSeconds = positiveOr(quickTimeoutSeconds, DEFAULT_QUICK_TIMEOUT_SECONDS);
            thoroughTimeoutSeconds = positiveOr(thoroughTimeoutSeconds, DEFAULT_THOROUGH_TIMEOUT_SECONDS);
            maxRetries = maxRetries == null || maxRetries < 0 ? DEFAULT_MAX_RETRIES : maxRetries;
        }

        @Override
        public AiProviders createProviders(AiUsageListener usageListener)
        {
            if (isBlank(apiKey) && isBlank(System.getenv(KEY_VARIABLE)))
            {
                throw new IllegalStateException("The Anthropic AI provider needs an API key: set " + KEY_VARIABLE
                        + " (or app.ai.anthropic.api-key). Get one at https://console.anthropic.com/.");
            }
            AnthropicOkHttpClient.Builder client = AnthropicOkHttpClient.builder().fromEnv().maxRetries(maxRetries);
            if (!isBlank(apiKey))
            {
                client.apiKey(apiKey);
            }
            if (!isBlank(baseUrl))
            {
                client.baseUrl(baseUrl);
            }
            return AnthropicProviders.create(client.build(), this, usageListener);
        }
    }

    /**
     * OpenAI, or any OpenAI-compatible server via {@code base-url}. Every request sends {@code reasoning_effort}, so
     * both models must be reasoning models. {@code organization} is optional (the SDK also reads
     * {@code OPENAI_ORG_ID}). {@code efficiency-model} defaults to {@code main-model}.
     */
    record OpenAi(String apiKey, String baseUrl, String organization, String mainModel, String efficiencyModel,
            Integer quickTimeoutSeconds, Integer thoroughTimeoutSeconds, Integer maxRetries)
            implements AiProviderSettings
    {

        public static final String DEFAULT_MAIN_MODEL = "gpt-5.1";
        public static final String KEY_VARIABLE = "OPENAI_API_KEY";

        public OpenAi
        {
            mainModel = orDefault(mainModel, DEFAULT_MAIN_MODEL);
            efficiencyModel = orDefault(efficiencyModel, mainModel);
            quickTimeoutSeconds = positiveOr(quickTimeoutSeconds, DEFAULT_QUICK_TIMEOUT_SECONDS);
            thoroughTimeoutSeconds = positiveOr(thoroughTimeoutSeconds, DEFAULT_THOROUGH_TIMEOUT_SECONDS);
            maxRetries = maxRetries == null || maxRetries < 0 ? DEFAULT_MAX_RETRIES : maxRetries;
        }

        @Override
        public AiProviders createProviders(AiUsageListener usageListener)
        {
            if (isBlank(apiKey) && isBlank(System.getenv(KEY_VARIABLE)))
            {
                throw new IllegalStateException("The OpenAI AI provider needs an API key: set " + KEY_VARIABLE
                        + " (or app.ai.openai.api-key). OpenAI-compatible servers that don't check keys "
                        + "still need a placeholder value.");
            }
            OpenAIOkHttpClient.Builder client = OpenAIOkHttpClient.builder().fromEnv().maxRetries(maxRetries);
            if (!isBlank(apiKey))
            {
                client.apiKey(apiKey);
            }
            if (!isBlank(baseUrl))
            {
                client.baseUrl(baseUrl);
            }
            if (!isBlank(organization))
            {
                client.organization(organization);
            }
            return OpenAiProviders.create(client.build(), this, usageListener);
        }
    }

    private static boolean isBlank(String s)
    {
        return s == null || s.isBlank();
    }

    private static int positiveOr(Integer value, int fallback)
    {
        return value == null || value <= 0 ? fallback : value;
    }

    private static String orDefault(String value, String fallback)
    {
        return isBlank(value) ? fallback : value;
    }
}
