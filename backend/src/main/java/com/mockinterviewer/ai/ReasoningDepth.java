package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * How deeply the model reasons on an {@link AiAction}: the effort level sent with the request (Anthropic's
 * {@code output_config.effort}, OpenAI's {@code reasoning_effort}; both accept these values). Fixed in code because
 * prompts and reply caps are tuned for them. Each depth also has its own configured timeout
 * ({@code quick-timeout-seconds}, {@code thorough-timeout-seconds}).
 */
@Getter
@RequiredArgsConstructor
public enum ReasoningDepth {

    /** The candidate or user is waiting for the reply: answer fast. */
    QUICK("low"),

    /** Quality matters more than speed (planning, evaluations, write-ups): think it through. */
    THOROUGH("medium");

    /** The effort level sent with the request. */
    private final String effort;
}
