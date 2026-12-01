package com.mockinterviewer.interview;

import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import java.util.List;

/**
 * Writes one round type's plan: one {@link InterviewQuestion} per slot, in order, through {@link Interview#plan}.
 * {@link InterviewService#start} has already validated the inputs, stored the format and round, and assigned the
 * panel and who asks each slot ({@code slots}, the introduction first when there is one); it runs inside that
 * transaction, so a failing AI call stores nothing. Planners never touch a repository: what they need from another
 * feature goes through its service.
 */
interface RoundPlanner
{

    /**
     * {@code requestedProblems}: catalog problems (by slug) the round was asked for, to fill the first main slots in
     * order (chosen by the candidate, so the repeat rules don't apply); empty when the app picks them.
     */
    void plan(Interview interview, List<PlanSlot> slots, boolean introduction, List<String> requestedProblems);

    /** Text with surrounding whitespace removed; null when there is none. */
    static String blankToNull(String s)
    {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
