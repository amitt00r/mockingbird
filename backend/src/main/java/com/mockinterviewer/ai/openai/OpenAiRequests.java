package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.config.AiProviderSettings;
import com.openai.core.RequestOptions;
import com.openai.models.ReasoningEffort;
import com.openai.models.chat.completions.ChatCompletion.Choice.FinishReason;
import com.openai.models.completions.CompletionUsage;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * What every OpenAI request shares, structured or chat: the model, reasoning effort and timeout an {@link AiAction}
 * runs with, and reading and logging token usage. The effort is always sent, so the configured models must be
 * reasoning models.
 */
@Slf4j
@RequiredArgsConstructor
class OpenAiRequests
{

    private final AiProviderSettings settings;

    /** The configured model for the tier {@code action} runs on. */
    String model(AiAction action)
    {
        return settings.model(action.getModelTier());
    }

    ReasoningEffort reasoningEffort(AiAction action)
    {
        return ReasoningEffort.of(action.getReasoningDepth().getEffort());
    }

    RequestOptions options(AiAction action)
    {
        return RequestOptions.builder().timeout(settings.timeout(action.getReasoningDepth())).build();
    }

    /** OpenAI counts cached tokens inside the prompt tokens and caches automatically, so writes aren't reported. */
    static TokenUsage usage(Optional<CompletionUsage> usage)
    {
        if (usage.isEmpty())
        {
            return TokenUsage.NONE;
        }
        CompletionUsage u = usage.get();
        long cached = u.promptTokensDetails().flatMap(CompletionUsage.PromptTokensDetails::cachedTokens).orElse(0L);
        return new TokenUsage(u.promptTokens() - cached, u.completionTokens(), cached, 0);
    }

    static void logCall(String label, String model, long startedNanos, TokenUsage usage, FinishReason finish)
    {
        log.info("OpenAI {} ({}) took {} ms ({}, finish {})", label, model,
                (System.nanoTime() - startedNanos) / 1_000_000, usage, finish);
    }
}
