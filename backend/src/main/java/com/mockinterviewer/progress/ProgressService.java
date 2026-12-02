package com.mockinterviewer.progress;

import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewService;
import com.mockinterviewer.interview.InterviewStatus;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.problem.ProblemRepository;
import com.mockinterviewer.progress.ProgressCalculator.QuestionFacts;
import com.mockinterviewer.progress.ProgressCalculator.ScoredInterview;
import com.mockinterviewer.progress.ProgressCalculator.ScoredQuestion;
import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** The candidate's progress dashboard, from every completed interview (abandoned ones have no question scores). */
@Service
@RequiredArgsConstructor
public class ProgressService
{

    private final InterviewService interviews;
    private final ProblemRepository problems;

    public ProgressDashboard dashboard()
    {
        List<Interview> completed = interviews.list(List.of(InterviewStatus.COMPLETED));
        Set<Long> problemIds = completed.stream()
                .flatMap(i -> i.mainPlan().stream())
                .map(InterviewQuestion::getCatalogProblemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Concept> mainConcepts = new HashMap<>();
        problems.findAllById(problemIds).forEach(p ->
        {
            if (p.getMainConcept() != null)
            {
                mainConcepts.put(p.getId(), p.getMainConcept());
            }
        });
        return ProgressCalculator.build(completed.stream().map(i -> scored(i, mainConcepts)).toList());
    }

    private static ScoredInterview scored(Interview i, Map<Long, Concept> mainConcepts)
    {
        List<ScoredQuestion> questions = new ArrayList<>();
        for (InterviewQuestion q : i.mainPlan())
        {
            Integer score = score(i, q);
            if (score != null)
            {
                QuestionFacts facts = new QuestionFacts(q.getTopic(), q.getCategories(),
                        mainConcepts.get(q.getCatalogProblemId()), q.getDesign() == null ? null : q.getDesign().topics(),
                        i.getFocusTopics());
                questions.add(new ScoredQuestion(ProgressCalculator.categories(i.getRoundType(), facts), title(q),
                        skipped(i, q), score));
            }
        }
        return new ScoredInterview(i.getId(), i.getAttempt(), i.getCompany().getName(), i.getRoundType(),
                i.getOverallScore(), Objects.requireNonNullElse(i.getCompletedAt(), i.getStartedAt()),
                i.getDesignReview(), questions);
    }

    /**
     * The question's overall score; interviews scored before overall scores existed fall back to the main answer's
     * score (0 when skipped). Null when the question was never reached.
     */
    private static Integer score(Interview i, InterviewQuestion q)
    {
        if (q.getOverallScore() != null)
        {
            return q.getOverallScore();
        }
        return i.getTurns().stream()
                .filter(t -> !t.isFollowUp() && t.getPlannedQuestion() == q && t.isResolved())
                .map(t -> t.isSkipped() ? Integer.valueOf(0) : t.getScore())
                .filter(Objects::nonNull)
                .reduce((first, last) -> last)
                .orElse(null);
    }

    /** The problem's title for catalog rounds, else what was asked. */
    private static String title(InterviewQuestion q)
    {
        if (q.getProblem() != null && q.getProblem().title() != null)
        {
            return q.getProblem().title();
        }
        if (q.getDesign() != null && q.getDesign().title() != null)
        {
            return q.getDesign().title();
        }
        return q.getText();
    }

    private static boolean skipped(Interview i, InterviewQuestion q)
    {
        return i.getTurns().stream().anyMatch(t -> !t.isFollowUp() && t.getPlannedQuestion() == q
                && t.isSkipped() && !anyAnswered(i, q));
    }

    private static boolean anyAnswered(Interview i, InterviewQuestion q)
    {
        return i.getTurns().stream().anyMatch(t -> t.getPlannedQuestion() == q && t.isAnswered());
    }
}
