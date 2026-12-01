package com.mockinterviewer.ai;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ReasoningDepth {

    QUICK("low"),
    THOROUGH("medium");

    private final String effort;
}
