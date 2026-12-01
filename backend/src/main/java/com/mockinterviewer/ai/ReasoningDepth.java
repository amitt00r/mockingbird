package com.mockinterviewer.ai;

/**
 * How deeply the model reasons on an {@link AiCall}: the effort level sent with the request (Anthropic's
 * {@code output_config.effort}, OpenAI's {@code reasoning_effort}; both accept these values). Fixed in code because
 * prompts and reply caps are tuned for them. Each depth also has its own configured timeout
 * ({@code quick-timeout-seconds}, {@code thorough-timeout-seconds}).
 */
public enum ReasoningDepth {

    /** The candidate or user is waiting for the reply: answer fast. */
    QUICK("low"),

    /** Quality matters more than speed (planning, evaluations, write-ups): think it through. */
    THOROUGH("medium");

    private final String effort;

    ReasoningDepth(String effort) {
        this.effort = effort;
    }

    /** The effort level sent with the request. */
    public String effort() {
        return effort;
    }
}
