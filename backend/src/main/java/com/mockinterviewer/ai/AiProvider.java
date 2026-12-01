package com.mockinterviewer.ai;

import java.util.List;

/**
 * Structured requests to the configured AI vendor: one stateless request answered as a record in {@link AiOutputs}.
 * One implementation per vendor ({@code ai.anthropic}, {@code ai.openai}); chats are {@code ai.chat.ChatProvider}'s.
 * Implementations throw {@link com.mockinterviewer.common.AiResponseException} for refusals, truncated or unusable
 * output, and let their SDK's exceptions through for transport, auth and rate-limit failures
 * ({@code common.ApiExceptionHandler} maps both vendors').
 */
public interface AiProvider
{

    /** Display name for logs and error messages, e.g. "Claude". */
    String displayName();

    /** The environment variable that holds the API key, for error messages. */
    String apiKeyVariable();

    /**
     * A single stateless request whose answer is the JSON shape of {@code type}. {@code action} picks the model,
     * effort and timeout and caps the reply.
     *
     * @param label what the request is for, for logs (e.g. "TurnDecision for interview 12")
     */
    <T> AiResult<T> structured(Class<T> type, AiAction action, String system, List<AiContent> content, String label);
}
