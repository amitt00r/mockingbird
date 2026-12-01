package com.mockinterviewer.interview;

import com.mockinterviewer.interviewer.Interviewer;
import java.util.List;
import java.util.Random;

/**
 * What the interviewers say around a coding round's catalog problems, from templates: the greeting, the
 * introduction question and the hand-offs between problems. A catalog problem's spoken prompt is neutral (it is
 * reused by every interview), so these lines make it sound like this panel talking to this candidate, with no AI
 * call.
 */
final class CodingScript
{

    /** Ways to ask for the introduction; one is picked at random per interview. */
    public static final List<String> INTRODUCTIONS = List.of(
            "To start, tell me a little about yourself.",
            "Before we get to the problems, could you walk me through your background and how you got to where you are today?",
            "Let's start with a quick introduction: what's your background, and what are you working on right now?",
            "First, tell me a bit about yourself and what drew you to this role.",
            "To kick things off, give me a quick elevator pitch of who you are as an engineer.",
            "Before we start coding, tell me about one or two things on your resume you're proudest of.");

    private CodingScript()
    {
    }

    /**
     * The opening line, said by {@code speaker}: "Hi Alex, I'm Priya, a staff engineer here." On a panel the
     * speaker introduces the others too.
     */
    static String greeting(String candidateName, Interviewer speaker, List<Interviewer> panel, InterviewMode mode)
    {
        StringBuilder sb = new StringBuilder("Hi ").append(firstName(candidateName)).append(", I'm ")
                .append(firstName(speaker.getName()));
        if (speaker.getTitle() != null && !speaker.getTitle().isBlank())
        {
            sb.append(", ").append(article(speaker.getTitle().strip())).append(' ').append(speaker.getTitle().strip());
        }
        List<String> others = panel.stream().filter(i -> !i.getId().equals(speaker.getId()))
                .map(i -> firstName(i.getName())).toList();
        if (mode == InterviewMode.PANEL && !others.isEmpty())
        {
            sb.append(", and with me today ").append(others.size() == 1 ? "is " : "are ").append(join(others));
        }
        return sb.append(". Thanks for joining.").toString();
    }

    static String introduction(Random random)
    {
        return INTRODUCTIONS.get(random.nextInt(INTRODUCTIONS.size()));
    }

    /**
     * What is said before problem {@code index} (0-based among the problems): the greeting when it opens the
     * interview, else a short transition, with a hand-off when a different panelist asks it.
     */
    static String lead(int index, boolean afterIntroduction, boolean newSpeaker, String greeting)
    {
        if (index == 0 && !afterIntroduction)
        {
            return greeting + " ";
        }
        String handOff = newSpeaker ? "I'll take this one. " : "";
        return index == 0 ? "Thanks for that. " + handOff + "Let's move on to the coding problem. "
                : handOff + "Let's move on to the next problem. ";
    }

    static String firstName(String name)
    {
        if (name == null || name.isBlank())
        {
            return "there";
        }
        return name.strip().split("\\s+")[0];
    }

    private static String article(String noun)
    {
        return "aeiouAEIOU".indexOf(noun.charAt(0)) >= 0 ? "an" : "a";
    }

    private static String join(List<String> names)
    {
        if (names.size() == 1)
        {
            return names.getFirst();
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }
}
