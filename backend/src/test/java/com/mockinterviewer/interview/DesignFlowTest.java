package com.mockinterviewer.interview;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.interview.DesignFlow.Status;
import com.mockinterviewer.interview.DesignFlow.Step;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DesignFlowTest
{

    private static final Random RANDOM = new Random(1);

    private static Status in(DesignPhase phase, long minutes)
    {
        return new Status(phase, minutes * 60);
    }

    private static Step resolve(TurnDecision d, Status s)
    {
        return DesignFlow.resolve(d, s, true, false, RANDOM);
    }

    @Test
    void theAiAdvancesOnePhaseAtATime()
    {
        Step step = resolve(TurnDecision.design(7, "", NextAction.FOLLOW_UP, true, "Draw it."), in(DesignPhase.SCOPE, 3));
        assertThat(step.action()).isEqualTo(NextAction.FOLLOW_UP);
        assertThat(step.phase()).isEqualTo(DesignPhase.HIGH_LEVEL);
        assertThat(step.question()).as("the AI's own line").isNull();
        assertThat(step.whiteboard()).isTrue();
    }

    @Test
    void stayingInAPhaseKeepsIt()
    {
        Step step = resolve(TurnDecision.design(7, "", NextAction.FOLLOW_UP, false, "Why?"), in(DesignPhase.DEEP_DIVE, 5));
        assertThat(step.phase()).isEqualTo(DesignPhase.DEEP_DIVE);
        assertThat(step.question()).isNull();
        assertThat(step.whiteboard()).isTrue();
    }

    @Test
    void finishingBeforeTheWrapUpMovesOnePhaseInstead()
    {
        Step step = resolve(TurnDecision.design(5, "", NextAction.END, false, ""), in(DesignPhase.SCOPE, 2));
        assertThat(step.action()).isEqualTo(NextAction.FOLLOW_UP);
        assertThat(step.phase()).as("never skips a phase").isEqualTo(DesignPhase.HIGH_LEVEL);
        assertThat(step.question()).isNotBlank();
    }

    @Test
    void aPhaseFarOverItsTimeIsMovedOnByCode()
    {
        // Scope's share is 9 minutes; 14 is past one and a half times that.
        Step step = resolve(TurnDecision.design(6, "", NextAction.FOLLOW_UP, false, "And the read ratio?"),
                in(DesignPhase.SCOPE, 14));
        assertThat(step.phase()).isEqualTo(DesignPhase.HIGH_LEVEL);
        assertThat(step.question()).isNotEqualTo("And the read ratio?").isNotBlank();
        // Just over budget is left to the AI (the prompt tells it to move on).
        assertThat(resolve(TurnDecision.design(6, "", NextAction.FOLLOW_UP, false, "Q"), in(DesignPhase.SCOPE, 10))
                .phase()).isEqualTo(DesignPhase.SCOPE);
    }

    @Test
    void theWrapUpFinishesTheProblem()
    {
        assertThat(resolve(TurnDecision.design(8, "", NextAction.END, false, ""), in(DesignPhase.WRAP_UP, 2)).action())
                .isEqualTo(NextAction.END);
        assertThat(DesignFlow.resolve(TurnDecision.design(8, "", NextAction.NEXT_QUESTION, false, ""),
                in(DesignPhase.WRAP_UP, 2), true, true, RANDOM).action()).isEqualTo(NextAction.NEXT_QUESTION);
        // A wrap-up that runs long ends even if the AI asks more.
        assertThat(resolve(TurnDecision.design(8, "", NextAction.FOLLOW_UP, false, "More?"), in(DesignPhase.WRAP_UP, 11))
                .action()).isEqualTo(NextAction.END);
    }

    @Test
    void theFollowUpCapStillEndsTheProblem()
    {
        Step step = DesignFlow.resolve(TurnDecision.design(5, "", NextAction.FOLLOW_UP, false, "Q"),
                in(DesignPhase.DEEP_DIVE, 3), false, true, RANDOM);
        assertThat(step.action()).isEqualTo(NextAction.NEXT_QUESTION);
    }

    @Test
    void phasesFillTheRoundsPlannedLength()
    {
        int total = 0;
        for (DesignPhase p : DesignPhase.values())
        {
            total += p.budgetMinutes();
        }
        assertThat(total).isEqualTo(RoundType.SYSTEM_DESIGN.format().minutesPerQuestion());
        assertThat(DesignPhase.WRAP_UP.next()).isEqualTo(DesignPhase.WRAP_UP);
    }
}
