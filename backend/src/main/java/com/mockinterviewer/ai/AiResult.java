package com.mockinterviewer.ai;

/** A structured answer and what the request cost. */
public record AiResult<T>(T value, TokenUsage usage) {
}
