package com.mockinterviewer.ai;

/**
 * How deeply the model reasons on an {@link AiCall}. Each depth has its own configured effort and timeout
 * ({@code quick-effort}/{@code quick-timeout-seconds}, {@code thorough-effort}/{@code thorough-timeout-seconds}).
 */
public enum ReasoningDepth {

    /** The candidate or user is waiting for the reply: answer fast. */
    QUICK,

    /** Quality matters more than speed (planning, evaluations, write-ups): think it through. */
    THOROUGH
}
