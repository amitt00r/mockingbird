package com.mockinterviewer.ai;

import static com.mockinterviewer.ai.PromptTemplates.model;

import com.mockinterviewer.ai.AiOutputs.CodeMethod;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.DiagramKind;
import com.mockinterviewer.ai.AiOutputs.ProblemExample;
import com.mockinterviewer.ai.InterviewAi.PhaseStatus;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewTurn;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.interview.TurnCode;
import com.mockinterviewer.interview.TurnWhiteboard;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.topic.TopicCatalog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the text sent to the model. The wording lives in {@code src/main/resources/prompts} ({@link PromptTemplates});
 * this class gathers the values each template needs, and formats the transcript, problems and design briefs, which
 * are data rather than instructions.
 */
final class InterviewPrompts
{

    public static final String SYSTEM = PromptTemplates.text("interview/system");

    /** The system prompt for writing catalog problems: no interview, resume or candidate involved. */
    public static final String CATALOG_SYSTEM = PromptTemplates.text("problems/system");

    /** Reading an uploaded resume into plain text: system prompt and task. */
    public static final String RESUME_SYSTEM = PromptTemplates.text("candidate/resume-system");
    public static final String RESUME_TASK = PromptTemplates.text("candidate/resume-task");

    /** Listing a resume's hard-to-recognise names and terms for Whisper: system prompt and task. */
    public static final String SPEECH_TERMS_SYSTEM = PromptTemplates.text("candidate/speech-terms-system");
    public static final String SPEECH_TERMS_TASK = PromptTemplates.text("candidate/speech-terms-task");

    /**
     * Ways to ask the candidate to introduce themselves, one per line. One is picked at random per interview so the
     * opener doesn't always come out as the stock "tell me about yourself".
     */
    public static final List<String> INTRODUCTION_ANGLES = PromptTemplates.text("interview/introduction-angles").lines()
            .filter(InterviewPrompts::notBlank).toList();
    public static final String TEST_FIELDS = PromptTemplates.text("problems/test-fields");
    public static final String PROBLEM_BODY_FIELDS = PromptTemplates.text("problems/problem-body-fields");
    public static final String STUDY_GUIDE_STEPS = PromptTemplates.text("interview/study-guide-steps");

    private InterviewPrompts()
    {
    }

    /** Stable per-interview context; sits before the transcript so it can be prompt-cached. */
    static String setup(Interview interview, int maxQuestions, int maxFollowUps)
    {
        Company company = interview.getCompany();
        RoundPrompts round = RoundPrompts.of(interview.getRoundType());
        boolean topics = interview.hasFocusTopics();
        return PromptTemplates.render("interview/setup", model(
                "candidate", interview.getCandidateName(),
                "targetRole", blankToEmpty(interview.getTargetRole()),
                "hasJobDescription", notBlank(interview.getJobDescription()),
                "panel", interview.getMode() == InterviewMode.PANEL,
                "formatLabel", round.formatLabel(),
                "reattempt", interview.isReattempt(),
                "attempt", interview.getAttempt(),
                "introduction", interview.hasIntroduction(),
                "maxQuestions", maxQuestions,
                "plural", maxQuestions != 1,
                "unit", round.unit(),
                "followUps", round.followUps(),
                "maxFollowUps", maxFollowUps,
                "guidance", round.guidance(),
                "companyName", company.getName(),
                "industry", blankToEmpty(company.getIndustry()),
                "companyDescription", blankToEmpty(company.getDescription()),
                "interviewFocus", blankToEmpty(company.getInterviewFocus()),
                "jobDescription", notBlank(interview.getJobDescription()) ? interview.getJobDescription().strip() : "",
                "hasRound", notBlank(interview.getRoundName()) || notBlank(interview.getRoundDescription()) || topics,
                "roundName", notBlank(interview.getRoundName()) ? interview.getRoundName().strip() : "",
                "roundBrief", notBlank(interview.getRoundDescription()) ? interview.getRoundDescription().strip() : "",
                "focusTopics", String.join("; ", interview.getFocusTopics()),
                // Empty while the panel is still being chosen (panelTask lists the candidates then).
                "hasInterviewers", !interview.getInterviewers().isEmpty(),
                "interviewers", interview.getInterviewers().stream().map(InterviewPrompts::interviewerModel).toList()));
    }

    /**
     * A piece of the transcript: text, the whiteboard image submitted with an answer, or the end of a turn (where a
     * request may be split into blocks so later requests find the turns so far in the prompt cache).
     */
    sealed interface Part permits Text, Image, TurnEnd
    {
    }

    record Text(String text) implements Part
    {
    }

    record Image(TurnWhiteboard whiteboard) implements Part
    {
    }

    /** Everything before this is a finished turn, rendered the same in the next request unless revised. */
    record TurnEnd() implements Part
    {
    }

    /** The transcript as plain text, whiteboard images left out (their outlines stay). */
    static String transcript(List<InterviewTurn> turns)
    {
        return transcript(turns, true);
    }

    /** As above; {@code introduction} says whether question 1 is the candidate's introduction. */
    static String transcript(List<InterviewTurn> turns, boolean introduction)
    {
        StringBuilder sb = new StringBuilder();
        for (Part part : transcriptParts(turns, introduction))
        {
            if (part instanceof Text(String text))
            {
                sb.append(text);
            }
        }
        return sb.toString();
    }

    /**
     * The transcript, with each answer's whiteboard image after it. A board usually grows over a question and its
     * follow-ups, so only the latest image per planned question is included; earlier answers point to it. Each turn
     * ends with a {@link TurnEnd}, and the closing tag comes last on its own, so a turn's text doesn't change when
     * later turns are added.
     */
    static List<Part> transcriptParts(List<InterviewTurn> turns)
    {
        return transcriptParts(turns, true);
    }

    /** As above; {@code introduction} says whether question 1 is the candidate's introduction. */
    static List<Part> transcriptParts(List<InterviewTurn> turns, boolean introduction)
    {
        return transcriptParts(turns, introduction, false);
    }

    /**
     * As above; with {@code everyBoard}, each answer keeps the board it was submitted with instead. Turn calls use it:
     * a new board is then added at the end rather than moved there, so the turns before it render the same and stay
     * in the prompt cache, where moving the one image would re-cache the whole transcript.
     */
    static List<Part> transcriptParts(List<InterviewTurn> turns, boolean introduction, boolean everyBoard)
    {
        List<Part> parts = new ArrayList<>();
        if (turns.isEmpty())
        {
            parts.add(new Text("<transcript>\n(no questions asked yet)\n</transcript>"));
            return parts;
        }
        // The last turn that carries a drawing, per planned question (keyed by the turn itself for legacy rows).
        Map<Object, InterviewTurn> latestDrawing = new HashMap<>();
        // Likewise the last turn with code: code is revised over a question, so only its latest version is shown.
        Map<Object, InterviewTurn> latestCode = new HashMap<>();
        for (InterviewTurn t : turns)
        {
            if (!t.isDropped() && t.hasWhiteboard())
            {
                latestDrawing.put(drawingKey(t), t);
            }
            if (!t.isDropped() && t.hasCode())
            {
                latestCode.put(drawingKey(t), t);
            }
        }
        StringBuilder sb = new StringBuilder("<transcript>\n");
        int main = 0;
        for (InterviewTurn t : turns)
        {
            if (t.isDropped())
            {
                continue; // left waiting when the interview ended; not part of what is evaluated
            }
            String label;
            if (t.isFollowUp())
            {
                label = "Follow-up to question " + main
                        + (t.getPhase() == null ? "" : " (phase: " + t.getPhase().label() + ")");
            }
            else
            {
                main++;
                String topic = t.getPlannedQuestion() == null ? null : t.getPlannedQuestion().getTopic();
                label = main == 1 && introduction ? "Question 1 (introduction)"
                        : "Question " + main + (notBlank(topic) ? " (topic: " + topic + ")" : "");
            }
            sb.append(label).append(", asked by ").append(t.getAskedBy().getName()).append(":\n")
                    .append(t.getQuestion()).append('\n');
            if (!t.isFollowUp() && t.getPlannedQuestion() != null && t.getPlannedQuestion().getProblem() != null)
            {
                sb.append("The problem on the candidate's screen:\n")
                        .append(problemText(t.getPlannedQuestion().getProblem())).append('\n');
            }
            if (!t.isFollowUp() && t.getPlannedQuestion() != null && t.getPlannedQuestion().getDesign() != null)
            {
                sb.append("(Phase: ").append(DesignPhase.SCOPE.label()).append(".)\n")
                        .append(designBrief(t.getPlannedQuestion().getDesign())).append('\n');
            }
            // In a design problem's phases the board opens by itself; nobody asked for a drawing.
            if (t.isWhiteboardRequested() && t.getPhase() == null)
            {
                sb.append("(The interviewer asked the candidate to use the whiteboard.)\n");
            }
            if (t.getCodeRequested() != null)
            {
                sb.append("(The interviewer asked the candidate to write ").append(t.getCodeRequested().label())
                        .append(" in the code editor.)\n");
            }
            if (t.isSkipped())
            {
                sb.append("(The candidate skipped this question.)\n");
            }
            else if (t.isAnswered())
            {
                sb.append("<candidate_answer>\n").append(t.getAnswer()).append("\n</candidate_answer>\n");
                appendCode(sb, t, latestCode);
                if (t.hasWhiteboard())
                {
                    if (everyBoard || latestDrawing.get(drawingKey(t)) == t)
                    {
                        sb.append("The candidate's whiteboard as submitted with this answer:\n");
                        parts.add(new Text(sb.toString()));
                        sb.setLength(0);
                        parts.add(new Image(t.getWhiteboard()));
                        String outline = t.getWhiteboard().getOutline();
                        sb.append("\n<whiteboard_outline>\n")
                                .append(notBlank(outline) ? outline.strip() : "(no labels)")
                                .append("\n</whiteboard_outline>\n");
                    }
                    else
                    {
                        sb.append("(The candidate drew on the whiteboard with this answer; the board was changed ")
                                .append("later in this question and its latest version is shown further on.)\n");
                    }
                }
            }
            sb.append('\n');
            parts.add(new Text(sb.toString()));
            sb.setLength(0);
            parts.add(new TurnEnd());
        }
        parts.add(new Text("</transcript>"));
        return parts;
    }

    private static void appendCode(StringBuilder sb, InterviewTurn t, Map<Object, InterviewTurn> latestCode)
    {
        if (!t.hasCode())
        {
            return;
        }
        if (latestCode.get(drawingKey(t)) != t)
        {
            sb.append("(The candidate wrote code with this answer; it was changed later in this question and its ")
                    .append("latest version is shown further on.)\n");
            return;
        }
        TurnCode code = t.getCode();
        sb.append("The candidate's code as submitted with this answer:\n<candidate_code language=\"")
                .append(code.getLanguage().label()).append("\">\n")
                .append(code.getSource().stripTrailing())
                .append("\n</candidate_code>\n");
        if (notBlank(code.getTestSummary()))
        {
            sb.append("Running this code against the problem's tests (examples and hidden tests):\n<test_results>\n")
                    .append(code.getTestSummary().strip()).append("\n</test_results>\n");
        }
    }

    private static Object drawingKey(InterviewTurn t)
    {
        InterviewQuestion q = t.getPlannedQuestion();
        return q == null ? t : q.getId() == null ? q : q.getId();
    }

    /**
     * Choosing the interviewers: the panel from the company's whole {@code roster}, then who asks each slot.
     * {@code slotTopics} are the main slots' topics in order (empty when the round has no focus topics).
     */
    static String panelTask(List<Interviewer> roster, InterviewMode mode, int panelSize, int mainQuestions,
            List<String> slotTopics)
    {
        return panelTask(roster, mode, panelSize, mainQuestions, true, slotTopics);
    }

    /** As above; {@code introduction} says whether slot 1 is the candidate's introduction. */
    static String panelTask(List<Interviewer> roster, InterviewMode mode, int panelSize, int mainQuestions,
            boolean introduction, List<String> slotTopics)
    {
        int first = introduction ? 2 : 1;
        List<Map<String, Object>> mainSlots = new ArrayList<>();
        for (int i = 0; i < mainQuestions; i++)
        {
            mainSlots.add(model("number", i + first, "topic", slotTopics.isEmpty() ? "" : slotTopics.get(i)));
        }
        return PromptTemplates.render("interview/panel-task", model(
                "panel", mode == InterviewMode.PANEL,
                "panelSize", panelSize,
                "roster", roster.stream().map(i ->
                {
                    Map<String, Object> m = interviewerModel(i);
                    m.put("id", String.valueOf(i.getId()));
                    return m;
                }).toList(),
                "introduction", introduction,
                "mainSlots", mainSlots));
    }

    /**
     * The task that writes a standard round's plan.
     *
     * @param introductionAngle how slot 1 asks the candidate to introduce themselves; null when the interview has
     *                          no introduction (every slot is a main question)
     */
    static String planTask(List<InterviewAi.PlanSlot> slots, InterviewMode mode, String introductionAngle)
    {
        boolean introduction = introductionAngle != null;
        List<Map<String, Object>> slotModels = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++)
        {
            InterviewAi.PlanSlot slot = slots.get(i);
            boolean introductionSlot = i == 0 && introduction;
            slotModels.add(model("number", i + 1, "askedBy", describe(slot.askedBy()),
                    "introductionSlot", introductionSlot,
                    "topic", introductionSlot || slot.topic() == null ? "" : slot.topic()));
        }
        return PromptTemplates.render("interview/plan-task", model(
                "slots", slotModels,
                "introduction", introduction,
                "introductionAngle", introductionAngle,
                "greeting", PromptTemplates.render("interview/greeting", model("panel", mode == InterviewMode.PANEL)),
                "topics", slots.stream().anyMatch(slot -> slot.topic() != null),
                "categoryGroups", TopicCatalog.CATEGORIES.stream()
                        .map(c -> model("name", c.name(), "topics", String.join(", ", c.topics())))
                        .toList()));
    }

    /**
     * Writes up catalog problems, each named by its classic title, with its difficulty, concepts and kind. The
     * result is stored and reused, so nothing in it may depend on an interview.
     */
    static String catalogProblemsTask(List<InterviewAi.CatalogRequest> requests)
    {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++)
        {
            InterviewAi.CatalogRequest r = requests.get(i);
            items.add(model("number", i + 1, "title", r.title(), "difficulty", r.difficulty(),
                    "design", r.kind().equals("DESIGN"), "concepts", String.join(", ", r.concepts())));
        }
        return PromptTemplates.render("problems/catalog-task", model("requests", items,
                "problemBodyFields", PROBLEM_BODY_FIELDS, "testFields", TEST_FIELDS));
    }

    /** Problems written before problems had tests: write tests and a reference solution for each. */
    static String writeTestsTask(List<InterviewQuestion> questions)
    {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++)
        {
            CodingProblem p = questions.get(i).getProblem();
            items.add(model("number", i + 1, "language", p.language() == null ? "JAVA" : p.language().name(),
                    "text", problemText(p)));
        }
        return PromptTemplates.render("problems/write-tests-task", model("problems", items,
                "testFields", TEST_FIELDS));
    }

    /**
     * Older coding rounds posed each problem as spoken text only: write each up in full, keeping it the same problem.
     */
    static String describeProblemsTask(List<InterviewQuestion> questions)
    {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++)
        {
            InterviewQuestion q = questions.get(i);
            items.add(model("number", i + 1, "askedBy", q.getAskedBy().getName(),
                    "language", q.getCodeLanguage() == null ? "Java" : q.getCodeLanguage().label(),
                    "text", q.getText().strip()));
        }
        return PromptTemplates.render("problems/describe-task", model("problems", items,
                "problemBodyFields", PROBLEM_BODY_FIELDS, "testFields", TEST_FIELDS));
    }

    /** A planned question as Claude should read it: for a coding problem, what was said plus the problem on screen. */
    static String questionText(InterviewQuestion question)
    {
        CodingProblem problem = question.getProblem();
        if (question.getDesign() != null)
        {
            return question.getText() + "\n" + designBrief(question.getDesign());
        }
        return problem == null ? question.getText()
                : question.getText() + "\n" + problemText(problem);
    }

    /** A design problem's interviewer brief, inside <design_brief> tags; the candidate never sees it. */
    static String designBrief(DesignProblem d)
    {
        StringBuilder sb = new StringBuilder("<design_brief title=\"").append(orDefault(d.title(), "Design problem"))
                .append("\">\n");
        briefSection(sb, "In scope", d.functional());
        briefSection(sb, "Out of scope (rule out if asked)", d.outOfScope());
        briefSection(sb, "Scale (give these numbers when asked)", d.scale());
        briefSection(sb, "Constraints", d.nonFunctional());
        briefSection(sb, "A sound design usually has", d.components());
        briefSection(sb, "Worth a deep dive", d.deepDives());
        briefSection(sb, "Common mistakes", d.pitfalls());
        return sb.append("</design_brief>").toString();
    }

    private static void briefSection(StringBuilder sb, String heading, List<String> items)
    {
        if (items.isEmpty())
        {
            return;
        }
        sb.append(heading).append(":\n");
        items.forEach(i -> sb.append("- ").append(i).append('\n'));
    }

    /** The coding problem as shown to the candidate, as text inside <problem> tags. */
    static String problemText(CodingProblem p)
    {
        StringBuilder sb = new StringBuilder("<problem title=\"").append(orDefault(p.title(), "Problem")).append("\">\n");
        sb.append(orDefault(p.statement(), "").strip()).append('\n');
        List<ProblemExample> examples = p.examples() == null ? List.of() : p.examples();
        for (int i = 0; i < examples.size(); i++)
        {
            ProblemExample e = examples.get(i);
            sb.append("\nExample ").append(i + 1).append(":\nInput: ").append(e.input())
                    .append("\nOutput: ").append(e.output()).append('\n');
            if (notBlank(e.explanation()))
            {
                sb.append("Explanation: ").append(e.explanation().strip()).append('\n');
            }
            if (e.diagram() != null && e.diagram().kind() != null && e.diagram().kind() != DiagramKind.NONE
                    && notBlank(e.diagram().data()))
            {
                sb.append("(Drawn as a ").append(e.diagram().kind().name().toLowerCase().replace('_', ' '))
                        .append(": ").append(e.diagram().data().strip()).append(")\n");
            }
        }
        if (p.constraints() != null && !p.constraints().isEmpty())
        {
            sb.append("\nConstraints:\n");
            p.constraints().forEach(c -> sb.append("- ").append(c).append('\n'));
        }
        if (p.signature() != null && p.signature().methods() != null)
        {
            sb.append("\nTo implement: class ").append(orDefault(p.signature().className(), "Solution")).append(" with ");
            List<String> methods = new ArrayList<>();
            for (CodeMethod m : p.signature().methods())
            {
                List<String> params = m.parameters() == null ? List.of()
                        : m.parameters().stream().map(x -> x.name() + ": " + x.type()).toList();
                methods.add(m.name() + "(" + String.join(", ", params) + ") -> " + m.returnType());
            }
            sb.append(String.join("; ", methods)).append('\n');
        }
        return sb.append("</problem>").toString();
    }

    static String turnTask(Interviewer followUpSpeaker, boolean followUpAllowed, boolean morePlanned)
    {
        return turnTask(followUpSpeaker, followUpAllowed, morePlanned, RoundType.STANDARD);
    }

    /** As above, for a round of {@code type} (whose follow-ups may have their own rules). */
    static String turnTask(Interviewer followUpSpeaker, boolean followUpAllowed, boolean morePlanned,
            RoundType type)
    {
        return turnTask(followUpSpeaker, followUpAllowed, morePlanned, type, null);
    }

    /**
     * As above; {@code phase} is where a system design problem stands (null for other rounds). Only what changes from
     * turn to turn: the rules it refers to are {@link #turnRules}, which sit in the cached setup.
     */
    static String turnTask(Interviewer followUpSpeaker, boolean followUpAllowed, boolean morePlanned,
            RoundType type, PhaseStatus phase)
    {
        return PromptTemplates.render("interview/turn-task", model(
                "followUpAllowed", followUpAllowed,
                "speaker", describe(followUpSpeaker),
                "morePlanned", morePlanned,
                "phase", phase == null ? "" : phaseModel(phase)));
    }

    /**
     * How every turn of a round of {@code type} is decided: the same on each turn, so turn calls send it with the
     * setup, before the first cache breakpoint, and pay full price only for the short {@link #turnTask}.
     */
    static String turnRules(RoundType type)
    {
        RoundPrompts rules = RoundPrompts.of(type);
        return PromptTemplates.render("interview/turn-rules", model(
                "design", type == RoundType.SYSTEM_DESIGN,
                "followUpRules", rules.followUpRules(),
                "turnRules", rules.turnRules(),
                "moveOn", rules.moveOn()));
    }

    /** Where the design problem stands, so the interviewer knows what this phase is for and how long it has run. */
    private static Map<String, Object> phaseModel(PhaseStatus status)
    {
        DesignPhase phase = status.phase();
        long minutes = Math.round(status.secondsInPhase() / 60.0);
        return model(
                "number", phase.ordinal() + 1,
                "count", DesignPhase.values().length,
                "label", phase.label(),
                "goal", phase.goal(),
                "minutes", minutes,
                "plural", minutes != 1,
                "budgetMinutes", phase.budgetMinutes(),
                "last", phase.isLast(),
                "overTime", status.secondsInPhase() > phase.budgetMinutes() * 60L,
                "nextLabel", phase.isLast() ? "" : phase.next().label());
    }

    static String finalTask(Interview interview)
    {
        int planned = interview.getPlannedQuestions();
        int answered = interview.attemptedQuestions();
        int skipped = interview.skippedQuestions();
        return PromptTemplates.render("interview/final-task", model(
                "planned", planned,
                "answered", answered,
                "skipped", skipped,
                "notReached", Math.max(0, planned - answered - skipped),
                "focusTopics", String.join("; ", interview.getFocusTopics()),
                "finalGuidance", RoundPrompts.of(interview.getRoundType()).finalGuidance()));
    }

    /**
     * Coaching after the interview: a model answer to one planned question and what to study. {@code outcome}
     * says what the candidate did with it ("answered", "skipped" or "not reached").
     */
    static String studyGuideTask(int position, String topic, String question, String outcome)
    {
        return PromptTemplates.render("interview/study-guide-task", model(
                "position", position,
                "topic", blankToEmpty(topic),
                "question", question,
                "answered", outcome.equals("answered"),
                "skipped", outcome.equals("skipped"),
                "notReached", !outcome.equals("answered") && !outcome.equals("skipped"),
                "steps", STUDY_GUIDE_STEPS));
    }

    /**
     * Coaching on one follow-up: {@code number} is its 1-based index among the follow-ups to question
     * {@code position}. {@code outcome} is "answered" or "skipped".
     */
    static String followUpStudyGuideTask(int position, String topic, int number, String followUp, String outcome)
    {
        return PromptTemplates.render("interview/follow-up-study-guide-task", model(
                "position", position,
                "number", number,
                "topic", blankToEmpty(topic),
                "followUp", followUp,
                "answered", "answered".equals(outcome),
                "steps", STUDY_GUIDE_STEPS));
    }

    /** An interviewer as the templates list them: the description line, expertise and background. */
    private static Map<String, Object> interviewerModel(Interviewer i)
    {
        return model("description", describe(i), "expertise", blankToEmpty(i.getExpertise()),
                "background", blankToEmpty(i.getBackground()));
    }

    /** "Priya (Staff Engineer, 12 years of experience)". */
    private static String describe(Interviewer i)
    {
        return PromptTemplates.render("interview/interviewer", model(
                "name", i.getName(),
                "title", blankToEmpty(i.getTitle()),
                "years", i.getYearsOfExperience() > 0 ? String.valueOf(i.getYearsOfExperience()) : ""));
    }

    private static String blankToEmpty(String s)
    {
        return notBlank(s) ? s : "";
    }

    private static boolean notBlank(String s)
    {
        return s != null && !s.isBlank();
    }

    private static String orDefault(String s, String fallback)
    {
        return notBlank(s) ? s : fallback;
    }
}
