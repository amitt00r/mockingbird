package com.mockinterviewer.interview;

import java.util.List;
import java.util.Random;

/**
 * What the interviewers say in a system design round when code, not the AI, writes the line: posing a catalog
 * problem, the introduction question, and the move into the next phase when code moves the problem on (the AI
 * tried to finish a problem early, or a phase ran well over its time). The greeting is the coding round's.
 */
final class DesignScript
{

    public static final List<String> INTRODUCTIONS = List.of(
            "To start, tell me a little about yourself.",
            "Before we get to the design problem, could you walk me through your background and what you're working on now?",
            "Let's start with a quick introduction: what's your background, and what kind of systems have you built?",
            "First, tell me a bit about yourself and the largest system you've worked on.");
    public static final List<String> TO_HIGH_LEVEL = List.of(
            "Okay, let's move on to the design. Sketch a high-level design on the whiteboard that covers what we've agreed, and talk me through it.",
            "Good, I think we've got enough on the requirements. Could you draw the main components on the whiteboard and walk me through how a request flows through them?",
            "Let's leave the requirements there. Put a high-level design on the whiteboard and talk me through the main pieces.");
    public static final List<String> TO_DEEP_DIVE = List.of(
            "Let's go deeper. Which part of this design do you think is the most critical or the hardest to get right? Pick one and walk me through it in detail.",
            "Okay, I'd like to dig into one area. Which component would you worry about most at this scale? Take me through how you'd build it.",
            "That gives us the big picture. Now pick the part of the design you think matters most and go into the details: data model, scaling and what can go wrong.");
    public static final List<String> TO_WRAP_UP = List.of(
            "We're getting close to time. If you were taking this to production, where are the bottlenecks, and what would you improve?",
            "Let's wrap up. What could fail in this design, how would you notice, and how would it recover?",
            "Before we finish: what would change in your design at ten times this scale, and what would you monitor?");

    private DesignScript()
    {
    }

    static String introduction(Random random)
    {
        return INTRODUCTIONS.get(random.nextInt(INTRODUCTIONS.size()));
    }

    /**
     * What is said before design problem {@code index} (0-based): the greeting when it opens the interview, else
     * a short transition, with a hand-off when a different panelist asks it.
     */
    static String lead(int index, boolean afterIntroduction, boolean newSpeaker, String greeting)
    {
        if (index == 0 && !afterIntroduction)
        {
            return greeting + " ";
        }
        String handOff = newSpeaker ? "I'll take this one. " : "";
        return index == 0 ? "Thanks for that. " + handOff + "Let's get into the design problem. "
                : handOff + "Let's move on to another design problem. ";
    }

    /** Said when code moves the problem into {@code phase}. */
    static String transition(DesignPhase phase, Random random)
    {
        List<String> lines = switch (phase)
        {
            case SCOPE -> List.of("Let's start with the requirements. What would you like to know?");
            case HIGH_LEVEL -> TO_HIGH_LEVEL;
            case DEEP_DIVE -> TO_DEEP_DIVE;
            case WRAP_UP -> TO_WRAP_UP;
        };
        return lines.get(random.nextInt(lines.size()));
    }
}
