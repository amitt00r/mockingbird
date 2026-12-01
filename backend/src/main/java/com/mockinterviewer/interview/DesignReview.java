package com.mockinterviewer.interview;

import java.util.List;

/**
 * A system design round's evaluation by phase, beyond the per-question scores: how the candidate did in each phase
 * (across the round's problems) and the red flags the interviewers saw. Stored as JSON on the interview.
 */
public record DesignReview(List<PhaseReview> phases, List<String> redFlags)
{

    public DesignReview
    {
        phases = phases == null ? List.of() : List.copyOf(phases);
        redFlags = redFlags == null ? List.of() : List.copyOf(redFlags);
    }

    /** One phase: a 0-10 score and why; null score when the candidate never reached it. */
    public record PhaseReview(DesignPhase phase, Integer score, String feedback)
    {
    }

    public boolean isEmpty()
    {
        return phases.isEmpty() && redFlags.isEmpty();
    }
}
