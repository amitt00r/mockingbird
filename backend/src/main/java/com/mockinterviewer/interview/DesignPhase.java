package com.mockinterviewer.interview;

/**
 * The four steps of a system design problem, in order (after ByteByteGo's framework for system design interviews),
 * with each one's share of a 60-minute problem. Code keeps them in order ({@link DesignFlow}): a problem starts in
 * {@link #SCOPE}, only ever moves one phase forward, and does not end before {@link #WRAP_UP}.
 */
public enum DesignPhase
{

    SCOPE("Scope", 9,
            "understand the problem and set the scope: the candidate asks about features, users and scale, "
                    + "traffic, platforms and constraints, and states their assumptions, before designing anything",
            "Answer each clarifying question plainly and consistently from the design brief (numbers included); "
                    + "for anything the brief doesn't cover, give a realistic answer and keep to it. Volunteer "
                    + "nothing they didn't ask about. If they start designing before they know what to build, "
                    + "pull them back to the requirements; rough estimates of traffic or storage belong here too and "
                    + "are not designing early. Move on once the core features, the scale and the key "
                    + "constraints are agreed."),
    HIGH_LEVEL("High-level design", 17,
            "propose a high-level design and get buy-in: the candidate draws the main components and data flow on "
                    + "the whiteboard, checks the scale with rough estimates, sketches the main APIs and data "
                    + "model where they matter, and walks a request or two through the design",
            "Open the phase with a short, open invitation and let the candidate decide how to start, what to draw "
                    + "and in what order. While they are making progress, let them carry on: react briefly, answer "
                    + "what they ask, and ask about something they said or drew only when it is unclear. The goal "
                    + "above is what you listen for, not a list to ask for: don't request a particular diagram, "
                    + "estimate, API, data model or walkthrough. If they believe they are done and something the "
                    + "core requirements need is missing, first ask an open question (\"does this cover everything "
                    + "we agreed?\"), then hint only if they still miss it. Act as a teammate: agree when the outline "
                    + "is sound, question it when it can't meet the requirements. If they go deep into one component "
                    + "before the outline is complete, suggest coming back to it later. Move on once there is an "
                    + "agreed end-to-end design that meets the core requirements."),
    DEEP_DIVE("Deep dive", 27,
            "go deep on the parts that matter most for this problem, as many as the time allows: data model and storage choices, "
                    + "scaling and partitioning, caching, consistency, the hardest algorithm, failure handling",
            "Let the candidate choose the area to start with and lead the way through it; the brief's deep dives "
                    + "are for judging their choice and for later, not an agenda. Suggest an area yourself only when "
                    + "they ask you to choose, can't settle on one, or pick something that hardly matters for this "
                    + "problem. Follow what they say and probe their own choices: trade-offs (\"why this over that?\"), "
                    + "bottlenecks, hot spots and the numbers, more so for a senior role. Once an area is settled, "
                    + "use the time left: ask what they would look at next, or take the same one further. If they have "
                    + "nothing more to raise, name an area their design left weak, as a concern and not a solution. When the agreed scope is "
                    + "small or the candidate gets through it quickly, go deeper than the brief: the internals of a "
                    + "component they chose, a harder constraint, a concurrency or failure case, or a new requirement "
                    + "that stretches the design (say that you are adding it). Choose what fits this design and role, "
                    + "and prefer real depth in one area to a quick tour of many. Move to the wrap-up when time is "
                    + "nearly up or nothing worthwhile is left to explore."),
    WRAP_UP("Wrap-up", 7,
            "wrap up: the candidate names the bottlenecks and how they would improve the design, what fails and "
                    + "how it recovers, how they would monitor and roll it out, and what changes at ten times the "
                    + "scale",
            "Open by asking the candidate to assess their own design, and let them choose what to raise. Then ask "
                    + "about what matters and they left out (bottlenecks, failure modes, monitoring, the next 10x of "
                    + "scale), one at a time. A "
                    + "candidate who calls the design perfect has missed the point: ask what they would change. "
                    + "Finish the problem once the main points are covered; don't open a new deep dive here.");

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

    /** This phase's share of a 60-minute problem. */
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
