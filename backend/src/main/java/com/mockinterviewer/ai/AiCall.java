package com.mockinterviewer.ai;

/**
 * Every kind of AI call the app makes, and how each one is run: how deeply the model reasons, which of the two
 * configured models answers it, and the most tokens its reply may use. Callers name the call; providers look up the
 * actual model, effort and timeout for it in their settings block ({@code config.AiProviderSettings}).
 *
 * <p>Reply caps are fixed here rather than configured because they only stop a runaway reply. They include the
 * model's thinking, and stay at or under 16k so requests that don't stream finish within the SDKs' HTTP timeouts.
 */
public enum AiCall {

    /** Choosing the interview panel, and who asks each question, from a company's interviewers. */
    CHOOSE_PANEL(ReasoningDepth.QUICK, ModelTier.EFFICIENCY, 8_000),
    /** Nikolai, the in-app assistant: chat and choosing which app actions to run. */
    ASSISTANT_CHAT(ReasoningDepth.QUICK, ModelTier.EFFICIENCY, 8_000),
    /** Scoring the candidate's latest answer and choosing what happens next. */
    EVALUATE_ANSWER(ReasoningDepth.QUICK, ModelTier.MAIN, 8_000),
    /** Writing every main question of an interview up front. */
    PLAN_QUESTIONS(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    /** The end-of-interview evaluation: a score for each question, a summary, strengths and improvements. */
    EVALUATE_INTERVIEW(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    /** "Ask AI" on a finished interview: a model answer and a reading list for one question. */
    WRITE_STUDY_GUIDE(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    /** Coding problem write-ups, tests and reference solutions: stored and reused, so never on the efficiency model. */
    WRITE_CODING_PROBLEMS(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000);

    private final ReasoningDepth reasoningDepth;
    private final ModelTier modelTier;
    private final long maxReplyTokens;

    AiCall(ReasoningDepth reasoningDepth, ModelTier modelTier, long maxReplyTokens) {
        this.reasoningDepth = reasoningDepth;
        this.modelTier = modelTier;
        this.maxReplyTokens = maxReplyTokens;
    }

    public ReasoningDepth reasoningDepth() {
        return reasoningDepth;
    }

    public ModelTier modelTier() {
        return modelTier;
    }

    public long maxReplyTokens() {
        return maxReplyTokens;
    }
}
