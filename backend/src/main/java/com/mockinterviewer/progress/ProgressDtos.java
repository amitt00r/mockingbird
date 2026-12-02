package com.mockinterviewer.progress;

import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.RoundType;
import java.time.Instant;
import java.util.List;

/** What the candidate's progress dashboard shows: per round type, how they score on each topic over time. */
public final class ProgressDtos
{

    private ProgressDtos()
    {
    }

    /** Every round type, in enum order, whether or not it has been practised. */
    public record ProgressDashboard(List<RoundProgress> rounds)
    {
    }

    /**
     * One round type over every completed interview of it (reattempts included). {@code averageScore} is the mean of
     * the interviews' totals (0-100); {@code phases} is only filled for system design.
     */
    public record RoundProgress(RoundType roundType, int interviews, Integer averageScore, Integer bestScore,
            int questions, List<TopicProgress> topics, List<PhaseProgress> phases)
    {
    }

    /**
     * One topic's main questions (introduction excluded) across those interviews. Scores are 0-10 overall question
     * scores; a skipped question counts as 0, an unreached one not at all. {@code averageScore} has one decimal.
     */
    public record TopicProgress(String topic, int questions, int answered, int skipped, Double averageScore,
            Integer bestScore, Integer latestScore, Instant lastPractised, List<QuestionScore> history)
    {
    }

    /** One scored question, newest first in {@link TopicProgress#history()}. */
    public record QuestionScore(Long interviewId, int attempt, String companyName, String title, boolean skipped,
            int score, Instant completedAt)
    {
    }

    /** A system design phase's mean score (0-10, one decimal) over the interviews that reached it. */
    public record PhaseProgress(DesignPhase phase, Double averageScore, int reached)
    {
    }
}
