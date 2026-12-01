package com.mockinterviewer.interview;

/**
 * The four steps of a system design problem, in order (after ByteByteGo's framework for system design interviews),
 * with each one's share of a 45-minute problem. Code keeps them in order ({@link DesignFlow}): a problem starts in
 * {@link #SCOPE}, only ever moves one phase forward, and does not end before {@link #WRAP_UP}.
 */
public enum DesignPhase
{

    SCOPE("Scope", 7,
            "understand the problem and set the scope: the candidate asks about features, users and scale, "
                    + "traffic, platforms and constraints, and states their assumptions, before designing anything",
            "Answer each clarifying question plainly and consistently from the design brief (numbers included); "
                    + "for anything the brief doesn't cover, give a realistic answer and keep to it. Volunteer "
                    + "nothing they didn't ask about. If they start designing before they know what to build, "
                    + "pull them back to the requirements. Move on once the core features, the scale and the key "
                    + "constraints are agreed."),
    HIGH_LEVEL("High-level design", 13,
            "propose a high-level design and get buy-in: the candidate draws the main components and data flow on "
                    + "the whiteboard, checks the scale with rough estimates, sketches the main APIs and data "
                    + "model where they matter, and walks a request or two through the design",
            "Ask for back-of-the-envelope estimates if they haven't done any, ask them to walk a concrete request "
                    + "through their diagram, and ask about any component or arrow that is unclear. Act as a "
                    + "teammate: agree when the outline is sound, push back when it can't meet the requirements. Do "
                    + "not let them go deep into one component yet. Move on once there is an agreed end-to-end "
                    + "design that meets the core requirements."),
    DEEP_DIVE("Deep dive", 20,
            "go deep on the one or two parts that matter most for this problem: data model and storage choices, "
                    + "scaling and partitioning, caching, consistency, the hardest algorithm, failure handling",
            "Choose the one or two areas to dig into, from the brief's deep dives, preferring what their own design "
                    + "left weakest, or agree on one with the candidate. Probe trade-offs (\"why this over that?\"), "
                    + "bottlenecks, hot spots and the numbers, more so for a senior role. Move to a second area once "
                    + "the first is settled, and on to the wrap-up when time is up."),
    WRAP_UP("Wrap-up", 5,
            "wrap up: the candidate names the bottlenecks and how they would improve the design, what fails and "
                    + "how it recovers, how they would monitor and roll it out, and what changes at ten times the "
                    + "scale",
            "Ask about bottlenecks, failure modes, monitoring and the next 10x of scale, one or two at a time. A "
                    + "candidate who calls the design perfect has missed the point: ask what they would change. "
                    + "Finish the problem after one or two exchanges.");

    private final String label;
    private final int budgetMinutes;
    private final String goal;
    private final String interviewer;

    DesignPhase(String label, int budgetMinutes, String goal, String interviewer)
    {
        this.label = label;
        this.budgetMinutes = budgetMinutes;
        this.goal = goal;
        this.interviewer = interviewer;
    }

    public String label()
    {
        return label;
    }

    /** This phase's share of a 45-minute problem. */
    public int budgetMinutes()
    {
        return budgetMinutes;
    }

    /** What the phase is for, for prompts ("understand the problem and set the scope: ..."). */
    public String goal()
    {
        return goal;
    }

    /** How the interviewer runs the phase, for prompts. */
    public String interviewer()
    {
        return interviewer;
    }

    /** The phase after this one; {@link #WRAP_UP} stays. */
    public DesignPhase next()
    {
        return this == WRAP_UP ? WRAP_UP : values()[ordinal() + 1];
    }

    public boolean isLast()
    {
        return this == WRAP_UP;
    }
}
