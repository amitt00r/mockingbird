package com.mockinterviewer.progress;

import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewService;
import com.mockinterviewer.interview.InterviewStatus;
import com.mockinterviewer.interview.QuestionTopics;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.progress.ProgressCalculator.ScoredInterview;
import com.mockinterviewer.progress.ProgressCalculator.ScoredQuestion;
import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The candidate's progress dashboard, from every completed interview (abandoned ones have no question scores). An
 * interview and its reattempts count once, at their best ({@link ProgressCalculator#bestAttempts}), with the overall
 * score across their attempts as the total.
 */
@Service
@RequiredArgsConstructor
public class ProgressService
{

    private final InterviewService interviews;
    private final ProblemService problems;

    public ProgressDashboard dashboard(Long candidateId)
    {
        List<Interview> completed = interviews.list(List.of(InterviewStatus.COMPLETED), candidateId);
        Set<Long> problemIds = completed.stream()
                .flatMap(i -> i.mainPlan().stream())
                .map(InterviewQuestion::getCatalogProblemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Concept> mainConcepts = problems.mainConcepts(problemIds);
        return ProgressCalculator.build(completed.stream().map(i -> scored(i, mainConcepts)).toList(),
                interviews.scoresAcrossAttempts(completed));
    }

    private static ScoredInterview scored(Interview i, Map<Long, Concept> mainConcepts)
    {
        List<ScoredQuestion> questions = new ArrayList<>();
        List<InterviewQuestion> main = i.mainPlan();
        for (int n = 0; n < main.size(); n++)
        {
            InterviewQuestion q = main.get(n);
            Integer score = i.questionScore(q);
            if (score != null)
            {
                questions.add(new ScoredQuestion(n + 1, QuestionTopics.categories(i, q, mainConcepts),
                        i.questionSkipped(q), score));
            }
        }
        Long family = i.isReattempt() ? i.getRetakeOf().getId() : i.getId();
        return new ScoredInterview(family, i.getRoundType(), i.getOverallScore(),
                Objects.requireNonNullElse(i.getCompletedAt(), i.getStartedAt()), i.getDesignReview(), questions);
    }
}
