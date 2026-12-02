package com.mockinterviewer.billing;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.UsageSource;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** What the billing dashboard and the interview report show about AI token usage. */
public final class BillingDtos
{

    private BillingDtos()
    {
    }

    /** Summed usage of some calls: {@code totalTokens} is everything sent and received, cached or not. */
    public record Totals(long calls, long inputTokens, long outputTokens, long cacheReadTokens,
            long cacheWriteTokens, long totalTokens)
    {

        public static final Totals NONE = new Totals(0, 0, 0, 0, 0, 0);

        static Totals of(List<AiUsageRecord> records)
        {
            TokenUsage sum = records.stream().map(AiUsageRecord::usage).reduce(TokenUsage.NONE, TokenUsage::plus);
            return new Totals(records.size(), sum.inputTokens(), sum.outputTokens(), sum.cacheReadTokens(),
                    sum.cacheWriteTokens(), sum.totalTokens());
        }
    }

    /** One day's total tokens by what they were for; every day of the range is listed, empty ones as zeros. */
    public record DayUsage(LocalDate date, long interviews, long nikolai, long other, long calls)
    {
    }

    public record ModelUsage(String provider, String model, Totals totals)
    {
    }

    public record ActionUsage(AiAction action, Totals totals)
    {
    }

    public record SourceUsage(UsageSource source, Totals totals)
    {
    }

    /**
     * One interview attempt's usage in the range. {@code interviewId} is null for calls of interviews that never
     * started (the start failed after an AI call); {@code deleted} when the interview has since been deleted.
     */
    public record InterviewUsage(Long interviewId, Long originalInterviewId, Integer attempt, String label,
            String roundType, boolean deleted, Instant lastUsedAt, Totals totals)
    {
    }

    /** Nikolai's usage in the range: totals, distinct conversations and the days he was used on. */
    public record NikolaiUsage(Totals totals, long conversations, List<ModelUsage> models)
    {
    }

    public record UsageDashboard(LocalDate from, LocalDate to, Totals totals, List<DayUsage> days,
            List<SourceUsage> sources, List<ModelUsage> models, List<ActionUsage> actions,
            List<InterviewUsage> interviews, NikolaiUsage nikolai)
    {
    }

    /**
     * One interview attempt's usage for its report: totals, by model and by action, and total tokens per planned
     * question (everything about it: its answers' scoring and its study guides) and per turn (scoring that answer,
     * a follow-up's study guide). Interview-wide calls (panel, plan, final evaluation) count only in the totals.
     */
    public record InterviewUsageDetail(Long interviewId, Totals totals, List<ModelUsage> models,
            List<ActionUsage> actions, Map<Long, Long> questionTokens, Map<Long, Long> turnTokens)
    {
    }
}
