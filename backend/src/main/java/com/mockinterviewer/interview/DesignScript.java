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
    /** The lines that open a phase are invitations: the candidate decides what to draw and where to go deep. */
    public static final List<String> TO_HIGH_LEVEL = List.of(
            "Okay, let's move on to the design. How would you approach it? The whiteboard is yours.",
            "Good, I think we've got enough on the requirements. Go ahead with your high-level design, starting wherever you like.",
            "Let's leave the requirements there. Over to you: take me through how you'd design this.");
    public static final List<String> TO_DEEP_DIVE = List.of(
            "Let's go deeper. Which part of this design would you like to dig into first?",
            "Okay, that gives us the big picture. Where do you think we should spend our time now?",
            "Let's get into the details. Pick the part you think matters most and take it from there.");
    public static final List<String> TO_WRAP_UP = List.of(
            "We're getting close to time. Looking back at your design, what do you think of it?",
            "Let's wrap up. If you had more time on this design, what would you look at next?",
            "Before we finish, step back and look at the whole design. What would you change or improve?");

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
