package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AiAction {

    CHOOSE_PANEL(ModelTier.EFFICIENCY, ReasoningDepth.QUICK, 8_000),
    ASSISTANT_CHAT(ModelTier.EFFICIENCY, ReasoningDepth.QUICK, 8_000),
    EVALUATE_ANSWER(ModelTier.MAIN, ReasoningDepth.QUICK, 8_000),
    PLAN_QUESTIONS(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    EVALUATE_INTERVIEW(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    WRITE_STUDY_GUIDE(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000),
    WRITE_CODING_PROBLEMS(ModelTier.MAIN, ReasoningDepth.THOROUGH, 16_000);

    private final ModelTier defaultModelTier;
    private final ReasoningDepth defaultReasoningDepth;
    private final long maxReplyTokens;
}
