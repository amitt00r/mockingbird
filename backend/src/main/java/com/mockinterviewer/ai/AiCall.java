package com.mockinterviewer.ai;

/**
 * Every kind of AI call the app makes, and how each one is run by default: how deeply the model reasons, which of the
 * two configured models answers it, and the most tokens its reply may use. Callers name the call. The reasoning depth
 * and model tier can be overridden per call in {@code app.ai.calls.<call>} ({@code config.AiCallSettings}); providers
 * then look up the actual model and timeout in their settings block ({@code config.AiProviderSettings}).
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
    /** Coding problem write-ups, tests and reference solutions: stored and reused, so on the main model by default. */
    WRITE_CODING_PROBLEMS(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000);

    private final ReasoningDepth defaultReasoningDepth;
    private final ModelTier defaultModelTier;
    private final long maxReplyTokens;

    AiCall(ReasoningDepth defaultReasoningDepth, ModelTier defaultModelTier, long maxReplyTokens) {
        this.defaultReasoningDepth = defaultReasoningDepth;
        this.defaultModelTier = defaultModelTier;
        this.maxReplyTokens = maxReplyTokens;
    }

    /** The reasoning depth unless {@code app.ai.calls.<call>.reasoning-depth} overrides it. */
    public ReasoningDepth defaultReasoningDepth() {
        return defaultReasoningDepth;
    }

    /** The model tier unless {@code app.ai.calls.<call>.model-tier} overrides it. */
    public ModelTier defaultModelTier() {
        return defaultModelTier;
    }

    public long maxReplyTokens() {
        return maxReplyTokens;
    }
}
