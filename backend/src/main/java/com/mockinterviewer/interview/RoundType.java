package com.mockinterviewer.interview;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * What kind of round the main questions make up. Each type's {@link RoundFormat} holds everything about it that is
 * data (name, limits, follow-up cap, how it is planned, which topics it suggests); what differs in behaviour is
 * chosen by exhaustive switches over this enum ({@code InterviewService.plannerFor}, {@code RoundPrompts}), so a new
 * type fails to compile until each of them handles it. The start form and the assistant's tool read the formats
 * ({@code GET /api/round-types}), so they need no change for a new type.
 * <p>
 * {@code STANDARD} mixes question types as suits the round, role and resume (and may still ask for code snippets or a
 * drawing); {@code CODING} is a data structures and algorithms round in which every main question is a problem
 * solved in the code editor; {@code SYSTEM_DESIGN} poses one problem from the design catalog (chosen by the candidate, or
 * picked on a focus topic), run through the four {@link DesignPhase}s on the whiteboard.
 */
public enum RoundType
{

    STANDARD(new RoundFormat("Standard",
            "Questions of any kind, chosen from the round, your resume and the company; some may still ask for a "
                    + "code snippet, a query or a diagram.",
            "question", 1, 10, null, null, 12, Planning.AI, List.of(), List.of())),

    CODING(new RoundFormat("Coding (DSA)",
            "Every question is a data structures and algorithms problem you solve in the code editor, followed by "
                    + "questions on complexity, edge cases and faster versions.",
            "problem", 1, 2, 2, 12, 30, Planning.CATALOG, List.of("Data Structures & Algorithms"), List.of())),

    SYSTEM_DESIGN(new RoundFormat("System Design",
            "One system to design on the whiteboard, in four steps: clarify the requirements, propose a high-level "
                    + "design, go deep on the critical parts, then wrap up with bottlenecks and failure modes.",
            "problem", 1, 1, 1, 30, 60, Planning.CATALOG, List.of(), List.of(DesignPhase.values())));

    /** How a round's main questions are written. */
    public enum Planning
    {
        /** The AI picks the panel, then one planning call writes every question. */
        AI,
        /** Questions are picked from a catalog in code and the panel rotates at random: no AI call at start. */
        CATALOG
    }

    /**
     * Everything about a round type that is data.
     *
     * @param label            shown in the start form and the tool description
     * @param summary          one sentence for the candidate on how the round runs
     * @param unit             what one main question is called ("problem"); {@link #units()} adds an s
     * @param defaultQuestions null = {@code app.ai.max-questions}, clamped to the range
     * @param followUpCap      null = {@code app.ai.max-follow-ups}; otherwise the AI decides how many follow-ups a
     *                         question needs and this only stops a runaway discussion
     * @param minutesPerQuestion the time one main question is given (introduction not counted), so a round's length
     *                         is {@link #minutes(int)} and a time limit becomes a question count, {@link #questionsFor}
     * @param topicCategories  topic catalog categories the start form suggests (empty = all; typing others works)
     * @param phases           the steps each main question goes through, in order (empty: none)
     */
    public record RoundFormat(String label, String summary, String unit, int minQuestions, int maxQuestions,
            Integer defaultQuestions, Integer followUpCap, int minutesPerQuestion, Planning planning,
            List<String> topicCategories,
            List<DesignPhase> phases)
    {

        public RoundFormat
        {
            topicCategories = List.copyOf(topicCategories);
            phases = List.copyOf(phases);
        }

        public int defaultQuestions(int configured)
        {
            return defaultQuestions != null ? defaultQuestions : Math.clamp(configured, minQuestions, maxQuestions);
        }

        public int maxFollowUps(int configured)
        {
            return followUpCap == null ? configured : Math.max(configured, followUpCap);
        }

        /** How long a round of this many main questions is meant to take. */
        public int minutes(int mainQuestions)
        {
            return mainQuestions * minutesPerQuestion;
        }

        /**
         * The most main questions that fit in {@code minutes}, within the type's range: at least the minimum even
         * when that runs over (a system design round is always its one 60-minute problem).
         */
        public int questionsFor(int minutes)
        {
            return Math.clamp(minutes / minutesPerQuestion, minQuestions, maxQuestions);
        }

        /** Whether the AI decides how many follow-ups a question gets, rather than a fixed maximum. */
        public boolean openEndedFollowUps()
        {
            return followUpCap != null;
        }

        public String units()
        {
            return unit + "s";
        }
    }

    private final RoundFormat format;

    RoundType(RoundFormat format)
    {
        this.format = format;
    }

    public RoundFormat format()
    {
        return format;
    }

    /** The type named (case ignored); {@link #STANDARD} for null or blank; IllegalArgumentException if unknown. */
    public static RoundType parse(String name)
    {
        return name == null || name.isBlank() ? STANDARD : valueOf(name.strip().toUpperCase(Locale.ROOT));
    }

    /** "STANDARD, CODING or ...", for messages and tool descriptions. */
    public static String names()
    {
        List<String> names = Arrays.stream(values()).map(Enum::name).toList();
        return names.size() == 1 ? names.getFirst()
                : String.join(", ", names.subList(0, names.size() - 1)) + " or " + names.getLast();
    }
}
