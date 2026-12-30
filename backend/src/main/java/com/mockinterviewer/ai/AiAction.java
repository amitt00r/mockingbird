package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AiAction
{
    CHOOSE_PANEL(ModelTier.EFFICIENCY, ReasoningDepth.QUICK, 8_000),
    /** Nikolai's chat: he reviews reports and draws diagrams, so he needs the main model. */
    ASSISTANT_CHAT(ModelTier.MAIN, ReasoningDepth.QUICK, 8_000),
    EVALUATE_ANSWER(ModelTier.MAIN, ReasoningDepth.QUICK, 8_000),
    PLAN_QUESTIONS(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    EVALUATE_INTERVIEW(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    WRITE_STUDY_GUIDE(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    WRITE_CODING_PROBLEMS(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    /** Transcribing an uploaded resume to plain text, once per upload; every interview reads the result, so main. */
    READ_RESUME(ModelTier.MAIN, ReasoningDepth.QUICK, 16_000),
    /** Listing the resume's names and terms a speech recogniser would get wrong, once per resume, for Whisper. */
    LIST_SPEECH_TERMS(ModelTier.EFFICIENCY, ReasoningDepth.QUICK, 8_000);

    private final ModelTier modelTier;
    private final ReasoningDepth reasoningDepth;
    private final long maxReplyTokens;
}
