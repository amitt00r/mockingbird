package com.mockinterviewer.interview;

import com.mockinterviewer.ai.TokenUsage;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Tokens every AI call for one interview used, summed (see {@link TokenUsage} for what each figure means). Columns are
 * nullable so ddl-auto can add them; rows that predate them load with all nulls, read as zero.
 */
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiUsageTotals
{

    @Column(name = "ai_input_tokens")
    private Long inputTokens;
    @Column(name = "ai_output_tokens")
    private Long outputTokens;
    @Column(name = "ai_cache_read_tokens")
    private Long cacheReadTokens;
    @Column(name = "ai_cache_write_tokens")
    private Long cacheWriteTokens;

    static AiUsageTotals of(TokenUsage usage)
    {
        AiUsageTotals totals = new AiUsageTotals();
        totals.inputTokens = usage.inputTokens();
        totals.outputTokens = usage.outputTokens();
        totals.cacheReadTokens = usage.cacheReadTokens();
        totals.cacheWriteTokens = usage.cacheWriteTokens();
        return totals;
    }

    TokenUsage toUsage()
    {
        return new TokenUsage(zero(inputTokens), zero(outputTokens), zero(cacheReadTokens), zero(cacheWriteTokens));
    }

    private static long zero(Long value)
    {
        return value == null ? 0 : value;
    }
}
