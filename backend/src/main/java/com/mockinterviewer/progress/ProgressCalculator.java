package com.mockinterviewer.progress;

import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.DesignReview;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.progress.ProgressDtos.PhaseProgress;
import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import com.mockinterviewer.progress.ProgressDtos.RoundProgress;
import com.mockinterviewer.progress.ProgressDtos.TopicProgress;
import com.mockinterviewer.topic.TopicCatalog;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Builds the progress dashboard from plain rows (pure, so it is tested without the database). Each question counts
 * under every one of its categories ({@link com.mockinterviewer.interview.QuestionTopics}), grouped by
 * {@link TopicCatalog#canonical} so "dynamic programming" and "Dynamic Programming" are one row.
 */
@UtilityClass
public class ProgressCalculator
{

    public static final String NO_TOPIC = "Other";

    /**
     * A completed interview: its type, total (0-100), design review (or null) and scored main questions.
     * {@code family} is the original interview's id, shared by its reattempts (null = an interview on its own).
     */
    public record ScoredInterview(Long family, RoundType roundType, Integer overallScore, Instant completedAt,
            DesignReview designReview, List<ScoredQuestion> questions)
    {

        public ScoredInterview(RoundType roundType, Integer overallScore, Instant completedAt,
                DesignReview designReview, List<ScoredQuestion> questions)
        {
            this(null, roundType, overallScore, completedAt, designReview, questions);
        }
    }

    /**
     * A main question with an overall score (0 when skipped); unreached ones are left out by the caller. It counts
     * under each of its {@code categories} (empty or blank = {@link #NO_TOPIC}). {@code number} is its main-question
     * number (1-based), which matches the same question across attempts of one interview (null = unmatched).
     */
    public record ScoredQuestion(Integer number, List<String> categories, boolean skipped, int score)
    {

        public ScoredQuestion
        {
            categories = categories == null ? List.of()
                    : categories.stream().filter(c -> c != null && !c.isBlank()).toList();
        }

        public ScoredQuestion(List<String> categories, boolean skipped, int score)
        {
            this(null, categories, skipped, score);
        }
    }

    public static ProgressDashboard build(List<ScoredInterview> interviews)
    {
        return build(interviews, Map.of());
    }

    /**
     * {@code scoresAcrossAttempts}: by family, the overall score of an interview with its reattempts (each question at
     * its best, {@code Interview.scoreAcrossAttempts}), used as that interview's total instead of its best attempt's.
     */
    public static ProgressDashboard build(List<ScoredInterview> interviews, Map<Long, Integer> scoresAcrossAttempts)
    {
        List<ScoredInterview> best = bestAttempts(interviews, scoresAcrossAttempts);
        return new ProgressDashboard(Arrays.stream(RoundType.values())
                .map(type -> round(type, best.stream().filter(i -> i.roundType() == type).toList()))
                .toList());
    }

    /**
     * One entry per interview, its reattempts folded in: the design review (and, without an overall score across
     * attempts, the total) of its best attempt (highest total, latest on a tie), each question's best score over all
     * attempts (matched by number, latest on a tie), and the latest attempt's completion time.
     */
    public static List<ScoredInterview> bestAttempts(List<ScoredInterview> interviews)
    {
        return bestAttempts(interviews, Map.of());
    }

    /** As {@link #bestAttempts(List)}, with a family's total from {@code scoresAcrossAttempts} when given. */
    public static List<ScoredInterview> bestAttempts(List<ScoredInterview> interviews,
            Map<Long, Integer> scoresAcrossAttempts)
    {
        Map<Object, List<ScoredInterview>> families = new LinkedHashMap<>();
        for (ScoredInterview i : interviews)
        {
            families.computeIfAbsent(i.family() != null ? i.family() : new Object(), k -> new ArrayList<>()).add(i);
        }
        return families.values().stream().map(attempts -> best(attempts, scoresAcrossAttempts)).toList();
    }

    private static ScoredInterview best(List<ScoredInterview> attempts, Map<Long, Integer> scoresAcrossAttempts)
    {
        if (attempts.size() == 1)
        {
            return attempts.getFirst();
        }
        Comparator<Instant> byTime = Comparator.nullsFirst(Comparator.naturalOrder());
        List<ScoredInterview> oldestFirst = attempts.stream()
                .sorted(Comparator.comparing(ScoredInterview::completedAt, byTime)).toList();
        ScoredInterview top = oldestFirst.getFirst();
        Map<Object, ScoredQuestion> questions = new LinkedHashMap<>();
        for (ScoredInterview attempt : oldestFirst)
        {
            if (Objects.requireNonNullElse(attempt.overallScore(), -1)
                    >= Objects.requireNonNullElse(top.overallScore(), -1))
            {
                top = attempt;
            }
            for (ScoredQuestion q : attempt.questions())
            {
                questions.merge(q.number() != null ? q.number() : new Object(), q,
                        (kept, later) -> later.score() >= kept.score() ? later : kept);
            }
        }
        Integer total = top.family() != null && scoresAcrossAttempts.containsKey(top.family())
                ? scoresAcrossAttempts.get(top.family()) : top.overallScore();
        return new ScoredInterview(top.family(), top.roundType(), total,
                oldestFirst.getLast().completedAt(), top.designReview(), List.copyOf(questions.values()));
    }

    private static RoundProgress round(RoundType type, List<ScoredInterview> interviews)
    {
        List<Integer> totals = interviews.stream().map(ScoredInterview::overallScore).filter(Objects::nonNull).toList();
        Map<String, List<QuestionScore>> byTopic = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (ScoredInterview i : interviews)
        {
            for (ScoredQuestion q : i.questions())
            {
                QuestionScore score = new QuestionScore(q.skipped(), q.score(), i.completedAt());
                Set<String> counted = new HashSet<>();
                List<String> categories = q.categories().isEmpty() ? List.of(NO_TOPIC) : q.categories();
                for (String category : categories)
                {
                    String name = TopicCatalog.canonical(category);
                    String key = TopicCatalog.key(name);
                    if (counted.add(key))
                    {
                        names.putIfAbsent(key, name);
                        byTopic.computeIfAbsent(key, k -> new ArrayList<>()).add(score);
                    }
                }
            }
        }
        List<TopicProgress> topics = byTopic.entrySet().stream()
                .map(e -> topic(names.get(e.getKey()), e.getValue()))
                .sorted(Comparator.comparing(TopicProgress::topic, String.CASE_INSENSITIVE_ORDER))
                .toList();
        // Distinct questions: one counted under several topics is still one question.
        int questions = interviews.stream().mapToInt(i -> i.questions().size()).sum();
        return new RoundProgress(type, interviews.size(), average(totals), totals.stream().max(Integer::compare)
                .orElse(null), questions, topics, type == RoundType.SYSTEM_DESIGN ? phases(interviews) : List.of());
    }

    /** One question's score under a topic, for working out the topic's figures. */
    private record QuestionScore(boolean skipped, int score, Instant completedAt)
    {
    }

    private static TopicProgress topic(String name, List<QuestionScore> scores)
    {
        List<QuestionScore> history = scores.stream()
                .sorted(Comparator.comparing(QuestionScore::completedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .reversed())
                .toList();
        List<Integer> values = history.stream().map(QuestionScore::score).toList();
        int skipped = (int) history.stream().filter(QuestionScore::skipped).count();
        QuestionScore latest = history.getFirst();
        return new TopicProgress(name, history.size(), history.size() - skipped, skipped, averageDecimal(values),
                values.stream().max(Integer::compare).orElse(null), latest.score(), latest.completedAt());
    }

    private static List<PhaseProgress> phases(List<ScoredInterview> interviews)
    {
        return Arrays.stream(DesignPhase.values()).map(phase ->
        {
            List<Integer> scores = interviews.stream()
                    .map(ScoredInterview::designReview).filter(Objects::nonNull)
                    .flatMap(r -> r.phases().stream())
                    .filter(p -> p.phase() == phase && p.score() != null && p.score() >= 0)
                    .map(DesignReview.PhaseReview::score)
                    .toList();
            return new PhaseProgress(phase, averageDecimal(scores), scores.size());
        }).toList();
    }

    private static Integer average(List<Integer> values)
    {
        return values.isEmpty() ? null
                : (int) Math.round(values.stream().mapToInt(Integer::intValue).average().orElse(0));
    }

    private static Double averageDecimal(List<Integer> values)
    {
        return values.isEmpty() ? null
                : Math.round(values.stream().mapToInt(Integer::intValue).average().orElse(0) * 10) / 10.0;
    }
}
