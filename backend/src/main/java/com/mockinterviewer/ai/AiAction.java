package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AiAction {

    CHOOSE_PANEL(ReasoningDepth.QUICK, ModelTier.EFFICIENCY, 8_000),
    ASSISTANT_CHAT(ReasoningDepth.QUICK, ModelTier.EFFICIENCY, 8_000),
    EVALUATE_ANSWER(ReasoningDepth.QUICK, ModelTier.MAIN, 8_000),
    PLAN_QUESTIONS(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    EVALUATE_INTERVIEW(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    WRITE_STUDY_GUIDE(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000),
    WRITE_CODING_PROBLEMS(ReasoningDepth.THOROUGH, ModelTier.MAIN, 16_000);

    private final ReasoningDepth defaultReasoningDepth;
    private final ModelTier defaultModelTier;
    private final long maxReplyTokens;
}
