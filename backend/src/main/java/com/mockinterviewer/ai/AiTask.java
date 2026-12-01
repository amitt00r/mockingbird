package com.mockinterviewer.ai;

import com.mockinterviewer.ai.AiProvider.Effort;

/**
 * What an AI call is for, and so how it is run: which configured effort, which configured model and the output cap.
 * Providers read the model and effort from their settings block ({@code config.AiProviderSettings}); the cap is fixed
 * here because it bounds a runaway reply, not quality. Caps include thinking tokens, so they leave room for it, and
 * stay at or under 16k so non-streaming requests finish within the SDKs' HTTP timeouts.
 */
public enum AiTask {

    /** Choosing the panel and who asks each slot from a company's roster. */
    PANEL(Effort.TURN, ModelRole.PANEL, 8_000),
    /** Writing every main question up front. */
    PLAN(Effort.FINAL, ModelRole.MAIN, 16_000),
    /** Scoring an answer and choosing the next step. */
    TURN(Effort.TURN, ModelRole.MAIN, 8_000),
    /** The end-of-interview evaluation. */
    FINAL_EVALUATION(Effort.FINAL, ModelRole.MAIN, 16_000),
    /** A model answer and reading list for one question. */
    STUDY_GUIDE(Effort.FINAL, ModelRole.MAIN, 16_000),
    /** Coding problem write-ups, tests and reference solutions (stored and reused, so never on a lighter model). */
    WRITE_PROBLEMS(Effort.FINAL, ModelRole.MAIN, 16_000),
    /** Nikolai, the in-app assistant: chat and tool routing. */
    ASSISTANT(Effort.TURN, ModelRole.ASSISTANT, 8_000);

    /** Which configured model a task runs on. */
    public enum ModelRole {
        /** {@code model}: everything that is the product (questions, scoring, evaluation, problems). */
        MAIN,
        /** {@code panel-model}: choosing ids from a roster. */
        PANEL,
        /** {@code assistant-model}: Nikolai. */
        ASSISTANT
    }

    private final Effort effort;
    private final ModelRole modelRole;
    private final long maxTokens;

    AiTask(Effort effort, ModelRole modelRole, long maxTokens) {
        this.effort = effort;
        this.modelRole = modelRole;
        this.maxTokens = maxTokens;
    }

    public Effort effort() {
        return effort;
    }

    public ModelRole modelRole() {
        return modelRole;
    }

    public long maxTokens() {
        return maxTokens;
    }
}
