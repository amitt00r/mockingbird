package com.mockinterviewer.ai.anthropic;

import com.anthropic.core.JsonValue;
import com.anthropic.core.RequestOptions;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.Usage;
import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.config.AiProviderSettings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * What every Anthropic request shares, structured or chat: the model, effort and timeout an {@link AiAction} runs
 * with, the refusal fallback, and reading, logging and reporting token usage.
 */
@Slf4j
@RequiredArgsConstructor
class AnthropicRequests
{

    /** Server-side refusal fallback: a declined request is retried on Anthropic's recommended model. */
    public static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    public static final String PROVIDER = "Claude";

    /** Claude 5.6 models stop with this (HTTP 200) when the output never matched the schema; the SDK has no constant. */
    public static final StopReason SCHEMA_ENFORCEMENT_FAILED = StopReason.of("schema_enforcement_failed");

    private final AiProviderSettings settings;
    private final AiUsageListener usageListener;

    /** The configured model for the tier {@code action} runs on. */
    String model(AiAction action)
    {
        return settings.model(action.getModelTier());
    }

    OutputConfig.Effort effort(AiAction action)
    {
        return OutputConfig.Effort.of(action.getReasoningDepth().getEffort());
    }

    RequestOptions options(AiAction action)
    {
        return RequestOptions.builder().timeout(settings.timeout(action.getReasoningDepth())).build();
    }

    /**
     * Server-side refusal fallback: a declined request is retried on Anthropic's recommended model. Claude Haiku has
     * none (a list of fallback models is rejected and "default" does nothing), so it is only sent to other models.
     */
    static void withRefusalFallback(MessageCreateParams.Builder params, String model)
    {
        if (!model.startsWith("claude-haiku"))
        {
            params.putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
    }

    static TokenUsage usage(Usage u)
    {
        return new TokenUsage(u.inputTokens(), u.outputTokens(), u.cacheReadInputTokens().orElse(0L),
                u.cacheCreationInputTokens().orElse(0L));
    }

    /** Logs a response and reports its usage, before its output is checked (a refusal still cost tokens). */
    void logCall(AiAction action, String label, String model, long startedNanos, TokenUsage usage, StopReason stop)
    {
        log.info("Claude {} ({}) took {} ms ({}, stop {})", label, model,
                (System.nanoTime() - startedNanos) / 1_000_000, usage, stop == null ? "none" : stop);
        usageListener.used(action, PROVIDER, model, usage);
    }
}
