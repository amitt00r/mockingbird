package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

/**
 * Keeps a system design problem's phases legal, as {@link TurnFlow#resolveAction} does for actions: the
 * AI says when to move on ({@link TurnDecision#advancePhase}), code makes sure the problem only moves one phase
 * forward at a time, never finishes before {@link DesignPhase#WRAP_UP}, and does not stay in a phase long past its
 * time. When code overrides the AI it asks the transition line itself ({@link DesignScript#transition}).
 */
final class DesignFlow
{

    /** A phase this far over its budget is moved on by code, whatever the AI decided. */
    public static final double HARD_LIMIT = 1.5;

    /** Where the problem being discussed stands: its current phase and how long the candidate has been in it. */
    record Status(DesignPhase phase, long secondsInPhase)
    {

        boolean overBudget()
        {
            return secondsInPhase > phase.budgetMinutes() * 60L;
        }

        boolean overHardLimit()
        {
            return secondsInPhase > phase.budgetMinutes() * 60L * HARD_LIMIT;
        }
    }

    /**
     * What happens next. {@code question} is the line code asks (a transition), or null to ask the AI's follow-up;
     * {@code phase} is the phase of that follow-up.
     */
    record Step(NextAction action, DesignPhase phase, String question, boolean whiteboard)
    {
    }

    private DesignFlow()
    {
    }

    /**
     * The status of the problem the latest turn belongs to: the latest turn's phase (SCOPE before any), timed from
     * when the first turn of that phase in this problem was asked until {@code now}. Wall clock, as in a real
     * interview: the interviewer's speaking time counts too.
     */
    static Status status(Interview interview, Instant now)
    {
        List<InterviewTurn> turns = interview.getTurns();
        if (turns.isEmpty())
        {
            return new Status(DesignPhase.SCOPE, 0);
        }
        InterviewQuestion question = turns.getLast().getPlannedQuestion();
        DesignPhase phase = turns.getLast().getPhase() == null ? DesignPhase.SCOPE : turns.getLast().getPhase();
        Instant since = turns.getLast().getAskedAt();
        for (int i = turns.size() - 1; i >= 0; i--)
        {
            InterviewTurn t = turns.get(i);
            DesignPhase p = t.getPhase() == null ? DesignPhase.SCOPE : t.getPhase();
            if (t.getPlannedQuestion() != question || p != phase)
            {
                break;
            }
            since = t.getAskedAt();
        }
        return new Status(phase, Math.max(0, Duration.between(since, now).toSeconds()));
    }

    static Step resolve(TurnDecision decision, Status status, boolean followUpAllowed, boolean morePlanned,
            Random random)
    {
        NextAction action = TurnFlow.resolveAction(decision.nextAction(), followUpAllowed, morePlanned);
        DesignPhase phase = status.phase();
        NextAction moveOn = morePlanned ? NextAction.NEXT_QUESTION : NextAction.END;
        if (action == NextAction.FOLLOW_UP)
        {
            if (phase.isLast())
            {
                // The wrap-up ran long: finish the problem rather than keep asking.
                return status.overHardLimit() ? new Step(moveOn, phase, null, false)
                        : new Step(action, phase, null, decision.whiteboard());
            }
            if (decision.advancePhase())
            {
                return new Step(action, phase.next(), null, boardFor(phase.next(), decision.whiteboard()));
            }
            if (status.overHardLimit())
            {
                DesignPhase next = phase.next();
                return new Step(action, next, DesignScript.transition(next, random), boardFor(next, false));
            }
            return new Step(action, phase, null, boardFor(phase, decision.whiteboard()));
        }
        // The AI wants to finish the problem: only from the wrap-up. Before that, move one phase on instead (the
        // candidate can still skip the problem).
        if (!phase.isLast() && followUpAllowed)
        {
            DesignPhase next = phase.next();
            return new Step(NextAction.FOLLOW_UP, next, DesignScript.transition(next, random), boardFor(next, false));
        }
        return new Step(action, phase, null, false);
    }

    /** The whiteboard is the canvas of the design and deep-dive phases, so it stays open there. */
    private static boolean boardFor(DesignPhase phase, boolean requested)
    {
        return phase == DesignPhase.HIGH_LEVEL || phase == DesignPhase.DEEP_DIVE || requested;
    }
}
