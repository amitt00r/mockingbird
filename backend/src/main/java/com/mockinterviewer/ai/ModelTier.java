package com.mockinterviewer.ai;

/** Which of the two configured models answers an {@link AiAction}. */
public enum ModelTier {

    /**
     * {@code main-model}: everything the interview's quality depends on (questions, scoring, evaluation, study
     * guides, coding problems).
     */
    MAIN,

    /** {@code efficiency-model}: routine calls a smaller, cheaper model handles well (the panel choice, Nikolai). */
    EFFICIENCY
}
