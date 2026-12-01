package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.PhaseScore;
import com.mockinterviewer.ai.AiOutputs.QuestionScore;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.problem.AttemptStatus;
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.problem.ProblemService.AttemptRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * How an interview ends: the final evaluation (per-question overall scores, the total computed by code, the design
 * review) or, with nothing answered, abandonment without an AI call; then the catalog attempts that steer future
 * problem picks. Runs inside the caller's transaction ({@link InterviewService}) and touches no repository.
 */
@Component
@Slf4j
@RequiredArgsConstructor
class InterviewCompletion
{

    private final InterviewAi ai;
    private final ProblemService problems;
    private final DesignService designs;

    /**
     * Stores how the candidate did on each catalog problem of an ended interview (originals and reattempts), for
     * future problem picks: answered, skipped or not reached, the overall score, the last submitted code's tests,
     * follow-ups and time.
     */
    void recordAttempts(Interview interview)
    {
        List<AttemptRecord> records = new ArrayList<>();
        Instant at = interview.getCompletedAt() != null ? interview.getCompletedAt() : Instant.now();
        for (InterviewQuestion q : interview.getPlan())
        {
            if (q.getCatalogProblemId() == null)
            {
                continue;
            }
            List<InterviewTurn> turns = interview.getTurns().stream()
                    .filter(t -> t.getPlannedQuestion() == q && !t.isDropped()).toList();
            InterviewTurn main = turns.stream().filter(t -> !t.isFollowUp()).findFirst().orElse(null);
            AttemptStatus status = main == null || !main.isResolved() ? AttemptStatus.NOT_REACHED
                    : main.isSkipped() ? AttemptStatus.SKIPPED : AttemptStatus.ANSWERED;
            Integer score = switch (status)
            {
                case SKIPPED -> 0;
                case ANSWERED -> q.getOverallScore();
                case NOT_REACHED -> null;
            };
            TurnCode lastTested = null;
            CodeLanguage language = null;
            for (InterviewTurn t : turns)
            {
                TurnCode code = t.getCode();
                if (code != null)
                {
                    language = code.getLanguage();
                    if (code.getTestsTotal() != null)
                    {
                        lastTested = code;
                    }
                }
            }
            int followUps = (int) turns.stream().filter(t -> t.isFollowUp() && t.isResolved()).count();
            List<Integer> times = turns.stream().map(InterviewTurn::getResponseSeconds).filter(x -> x != null).toList();
            records.add(new AttemptRecord(q.getCatalogProblemId(), interview.getId(), q.getId(),
                    interview.getCandidateName(), language, status, score,
                    lastTested == null ? null : lastTested.getTestsPassed(),
                    lastTested == null ? null : lastTested.getTestsTotal(), followUps,
                    times.isEmpty() ? null : times.stream().mapToInt(Integer::intValue).sum(), at));
        }
        problems.recordAttempts(interview.getId(), records);
        recordDesignAttempts(interview, at);
    }

    /** As above for a system design round's catalog problems, so they don't come up again too soon. */
    private void recordDesignAttempts(Interview interview, Instant at)
    {
        List<DesignService.AttemptRecord> records = new ArrayList<>();
        for (InterviewQuestion q : interview.getPlan())
        {
            if (q.getDesign() == null || q.getDesign().slug() == null)
            {
                continue;
            }
            InterviewTurn main = interview.getTurns().stream()
                    .filter(t -> t.getPlannedQuestion() == q && !t.isDropped() && !t.isFollowUp())
                    .findFirst().orElse(null);
            AttemptStatus status = main == null || !main.isResolved() ? AttemptStatus.NOT_REACHED
                    : main.isSkipped() ? AttemptStatus.SKIPPED : AttemptStatus.ANSWERED;
            Integer score = switch (status)
            {
                case SKIPPED -> 0;
                case ANSWERED -> q.getOverallScore();
                case NOT_REACHED -> null;
            };
            records.add(new DesignService.AttemptRecord(q.getDesign().slug(), interview.getCandidateName(), status,
                    score));
        }
        designs.recordAttempts(interview.getId(), at, records);
    }

    /** Scores the interview, or abandons it if every question was skipped (nothing to evaluate). */
    void finishOrAbandon(Interview interview)
    {
        if (interview.hasAnsweredTurns())
        {
            finish(interview);
        }
        else
        {
            interview.abandon();
            log.info("Interview {} abandoned after {} with no answers, AI usage {}", interview.getId(),
                    Values.seconds(interview.durationSeconds()), interview.getAiUsage());
            recordAttempts(interview);
        }
    }

    void finish(Interview interview)
    {
        FinalEvaluation eval = ai.finalEvaluation(interview);
        recordQuestionScores(interview, eval.questionScores());
        interview.complete(interview.scoreFromQuestions(), eval.summary(),
                Values.nullToEmpty(eval.strengths()), Values.nullToEmpty(eval.improvements()));
        if (interview.getRoundType() == RoundType.SYSTEM_DESIGN)
        {
            interview.recordDesignReview(designReview(eval));
        }
        recordAttempts(interview);
        log.info("Interview {} completed: score {}/100, {}/{} questions attempted, session {}, answering {}, "
                + "AI usage {}", interview.getId(), interview.getOverallScore(), interview.attemptedQuestions(),
                interview.getPlannedQuestions(), Values.seconds(interview.durationSeconds()),
                Values.seconds(interview.answeringSeconds()), interview.getAiUsage());
    }

    /** The phase scores (one per phase, the AI's first for each; -1 = not reached) and red flags, kept tidy. */
    static DesignReview designReview(FinalEvaluation eval)
    {
        Map<DesignPhase, PhaseScore> byPhase = new HashMap<>();
        for (PhaseScore p : Values.nullToEmpty(eval.phaseScores()))
        {
            if (p != null && p.phase() != null)
            {
                byPhase.putIfAbsent(p.phase(), p);
            }
        }
        List<DesignReview.PhaseReview> phases = new ArrayList<>();
        for (DesignPhase phase : DesignPhase.values())
        {
            PhaseScore p = byPhase.get(phase);
            if (p != null)
            {
                phases.add(new DesignReview.PhaseReview(phase, p.score() < 0 ? null : Values.clamp(p.score(), 0, 10),
                        Values.blankToNull(p.feedback())));
            }
        }
        List<String> flags = Values.nullToEmpty(eval.redFlags()).stream().map(Values::blankToNull)
                .filter(f -> f != null).toList();
        return new DesignReview(phases, flags);
    }

    /**
     * Stores each planned question's overall score. {@code scores} are by transcript number (the Nth main question
     * asked, as {@code InterviewPrompts.transcript} labels them); skipped questions score 0 without the AI, and an
     * answered question the AI left out gets the average of its turn scores.
     */
    private static void recordQuestionScores(Interview interview, List<QuestionScore> scores)
    {
        Map<Integer, QuestionScore> byNumber = new HashMap<>();
        for (QuestionScore s : Values.nullToEmpty(scores))
        {
            if (s != null)
            {
                byNumber.putIfAbsent(s.question(), s);
            }
        }
        int number = 0;
        for (InterviewTurn t : interview.getTurns())
        {
            if (t.isDropped() || t.isFollowUp())
            {
                continue;
            }
            number++;
            InterviewQuestion question = t.getPlannedQuestion();
            if (question == null)
            {
                continue;
            }
            if (t.isSkipped())
            {
                question.recordOverall(0, null);
            }
            else if (t.isAnswered())
            {
                QuestionScore s = byNumber.get(number);
                question.recordOverall(
                        s == null ? averageTurnScore(interview, question) : Values.clamp(s.score(), 0, 10),
                        s == null || s.feedback() == null || s.feedback().isBlank() ? null : s.feedback().strip());
            }
        }
    }

    /** The rounded average score of a question's resolved turns, follow-ups included (skips count as 0). */
    private static int averageTurnScore(Interview interview, InterviewQuestion question)
    {
        return (int) Math.round(interview.getTurns().stream()
                .filter(t -> t.getPlannedQuestion() == question && t.isResolved() && t.getScore() != null)
                .mapToInt(InterviewTurn::getScore).average().orElse(0));
    }
}
