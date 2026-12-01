package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Every AI action the app performs, and how each one is run by default: how deeply the model reasons, which of the
 * two configured models answers it, and the most tokens its reply may use. Callers name the action. The reasoning
 * depth and model tier can be overridden per action in {@code app.ai.actions.<action>}
 * ({@code config.AiActionSettings}); providers then look up the actual model and timeout in their settings block
 * ({@code config.AiProviderSettings}).
 *
 * <p>Reply caps are fixed here rather than configured because they only stop a runaway reply. They include the
 * model's thinking, and stay at or under 16k so requests that don't stream finish within the SDKs' HTTP timeouts.
 */
@Getter
@RequiredArgsConstructor
public enum AiAction {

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

    /** The reasoning depth unless {@code app.ai.actions.<action>.reasoning-depth} overrides it. */
    private final ReasoningDepth defaultReasoningDepth;

    /** The model tier unless {@code app.ai.actions.<action>.model-tier} overrides it. */
    private final ModelTier defaultModelTier;

    /** The most tokens the reply may use, thinking included. */
    private final long maxReplyTokens;
}
