package com.mockinterviewer.ai;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.InterviewPlan;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.AiOutputs.ProblemLanguage;
import com.mockinterviewer.ai.AiOutputs.ProblemSet;
import com.mockinterviewer.ai.AiOutputs.ProblemTestSet;
import com.mockinterviewer.ai.AiOutputs.ProblemTests;
import com.mockinterviewer.ai.AiOutputs.ResumeTranscript;
import com.mockinterviewer.ai.AiOutputs.SpeechTerms;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.common.PdfText;
import com.mockinterviewer.config.AiProperties;
import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewTurn;
import com.mockinterviewer.interviewer.Interviewer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * All AI calls for an interview, through whichever {@link AiProvider} is configured. Each call is a single stateless request: system prompt, then one user
 * message holding [resume, interview setup (cache breakpoint), transcript, task]. The transcript is rebuilt
 * from the database every time, so there is no conversation state to keep in sync with the API.
 */
@Service
@RequiredArgsConstructor
public class InterviewAi
{

    public static final String RESUME_TITLE = "Candidate resume";

    private final AiProvider provider;
    private final AiProperties props;

    /**
     * One slot in the interview plan: who asks it and, when the round has focus topics, the topic it must cover
     * (null for the introduction and for slots the AI chooses the area of).
     */
    /** Where a system design problem stands when the candidate answers: its phase and how long it has run. */
    public record PhaseStatus(DesignPhase phase, long secondsInPhase)
    {
    }

    public record PlanSlot(Interviewer askedBy, String topic)
    {
    }

    /**
     * Chooses the interviewers from the company's {@code roster} using the full context (resume, role, job
     * description, round, company), and who asks each slot. {@code interview} is the draft being started, still
     * without a panel. The answer is advisory: {@code InterviewerAssigner} enforces sizes and ids.
     *
     * @param slotTopics the main slots' topics in order, empty when the round has no focus topics
     */
    public PanelAssignment assignPanel(Interview interview, List<Interviewer> roster, int panelSize,
            List<String> slotTopics)
    {
        return request(PanelAssignment.class, AiAction.CHOOSE_PANEL, interview, InterviewPrompts.panelTask(roster,
                interview.getMode(), panelSize, interview.mainQuestions(), interview.hasIntroduction(), slotTopics));
    }

    /**
     * Writes every main question up front, one per slot; {@code slots} says who asks each and on what topic
     * (slot 1 is the introduction, when the interview has one). Returns exactly {@code slots.size()} questions or
     * throws.
     */
    public List<PlannedQuestion> planInterview(Interview interview, List<PlanSlot> slots)
    {
        InterviewPlan plan = request(InterviewPlan.class, AiAction.PLAN_QUESTIONS, interview,
                InterviewPrompts.planTask(slots, interview.getMode(),
                        interview.hasIntroduction() ? randomIntroductionAngle() : null));
        List<PlannedQuestion> questions = plan.questions() == null ? List.of() : plan.questions();
        if (questions.size() < slots.size()
                || questions.stream().limit(slots.size()).anyMatch(q -> q.question() == null || q.question().isBlank()))
        {
            throw new AiResponseException("The AI returned an incomplete interview plan. Please try again.");
        }
        return questions.subList(0, slots.size());
    }

    /** A catalog problem to write up: its classic title, difficulty, concepts (labels) and kind (FUNCTION/DESIGN). */
    public record CatalogRequest(String title, String difficulty, List<String> concepts, String kind)
    {
    }

    /**
     * Writes up catalog problems in one lean call: no resume, setup or transcript, since the result is stored and
     * reused by every interview. Returns one problem per request, in order, titled as requested, or throws.
     */
    public List<CodingProblem> writeCatalogProblems(List<CatalogRequest> requests)
    {
        ProblemSet set = AiUsageContext.with(AiUsageContext.Tag.catalog(), () -> provider.structured(
                ProblemSet.class, AiAction.WRITE_CODING_PROBLEMS, InterviewPrompts.CATALOG_SYSTEM,
                List.of(new AiContent.Text(InterviewPrompts.catalogProblemsTask(requests))),
                "ProblemSet for the problem catalog (" + requests.size() + ")").value());
        List<CodingProblem> problems = set == null || set.problems() == null ? List.of() : set.problems();
        if (incomplete(problems, requests.size()))
        {
            throw new AiResponseException("The AI returned incomplete problems. Please try again.");
        }
        List<CodingProblem> titled = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++)
        {
            CodingProblem p = problems.get(i);
            titled.add(new CodingProblem(p.topic(), requests.get(i).title(), p.spokenPrompt(), p.statement(),
                    p.examples(), p.constraints(), p.signature(), p.language() == null ? ProblemLanguage.JAVA : p.language(),
                    p.tests(), p.compare(), p.referenceSolution()));
        }
        return titled;
    }

    private static boolean incomplete(List<CodingProblem> problems, int count)
    {
        return problems.size() < count || problems.stream().limit(count).anyMatch(p -> blank(p.spokenPrompt())
                || blank(p.statement()) || p.signature() == null || p.signature().methods() == null
                || p.signature().methods().isEmpty());
    }

    /**
     * Reads an uploaded resume into plain text, once per upload: a PDF goes as the PDF, so the model sees its layout
     * (columns, scanned pages) rather than what text extraction makes of it. {@code resume} is false when the file
     * isn't a resume.
     */
    public ResumeTranscript readResume(String fileName, byte[] data, boolean pdf)
    {
        return AiUsageContext.with(AiUsageContext.Tag.resume(), () -> provider.structured(ResumeTranscript.class,
                AiAction.READ_RESUME, InterviewPrompts.RESUME_SYSTEM,
                List.of(new AiContent.Document(RESUME_TITLE, data, pdf), new AiContent.Text(InterviewPrompts.RESUME_TASK)),
                "ResumeTranscript for " + fileName).value());
    }

    /**
     * Lists the names and terms in a resume that a speech recogniser would likely get wrong (project, product and
     * company names, technologies, acronyms), so Whisper can be told about them when the candidate speaks.
     */
    public SpeechTerms listSpeechTerms(String resumeText)
    {
        return AiUsageContext.with(AiUsageContext.Tag.resume(), () -> provider.structured(SpeechTerms.class,
                AiAction.LIST_SPEECH_TERMS, InterviewPrompts.SPEECH_TERMS_SYSTEM,
                List.of(new AiContent.Text("<resume>\n" + resumeText + "\n</resume>\n\n" + InterviewPrompts.SPEECH_TERMS_TASK)),
                "SpeechTerms").value());
    }

    /**
     * Writes up coding problems that an older round posed only as spoken text, keeping each problem as it was.
     * Returns exactly one problem per question, in order, or throws.
     */
    public List<CodingProblem> describeProblems(Interview interview, List<InterviewQuestion> questions)
    {
        ProblemSet set = request(ProblemSet.class, AiAction.WRITE_CODING_PROBLEMS, interview,
                InterviewPrompts.describeProblemsTask(questions));
        List<CodingProblem> problems = set.problems() == null ? List.of() : set.problems();
        if (problems.size() < questions.size() || problems.stream().limit(questions.size()).anyMatch(p ->
                blank(p.statement()) || blank(p.spokenPrompt()) || p.signature() == null
                        || p.signature().methods() == null || p.signature().methods().isEmpty()))
        {
            throw new AiResponseException("The AI returned incomplete problems. Please try again.");
        }
        return problems.subList(0, questions.size());
    }

    /** Tests and a reference solution for problems written before problems had them, one per question, in order. */
    public List<ProblemTests> writeTests(Interview interview, List<InterviewQuestion> questions)
    {
        ProblemTestSet set = request(ProblemTestSet.class, AiAction.WRITE_CODING_PROBLEMS, interview,
                InterviewPrompts.writeTestsTask(questions));
        List<ProblemTests> tests = set.problems() == null ? List.of() : set.problems();
        if (tests.size() < questions.size() || tests.stream().limit(questions.size())
                .anyMatch(t -> t.tests() == null || t.tests().isEmpty()))
        {
            throw new AiResponseException("The AI returned incomplete tests. Please try again.");
        }
        return tests.subList(0, questions.size());
    }

    private static boolean blank(String s)
    {
        return s == null || s.isBlank();
    }

    /** Scores the latest answer and decides whether to probe it with a follow-up or move to the next planned question. */
    public TurnDecision nextTurn(Interview interview, Interviewer followUpSpeaker, boolean followUpAllowed,
            boolean morePlanned)
    {
        return request(TurnDecision.class, AiAction.EVALUATE_ANSWER, interview,
                InterviewPrompts.turnTask(followUpSpeaker, followUpAllowed, morePlanned, interview.getRoundType()),
                null, latestAnswered(interview));
    }

    /** A system design turn: as above, told the problem's phase and how long it has run. */
    public TurnDecision nextDesignTurn(Interview interview, Interviewer followUpSpeaker, boolean followUpAllowed,
            boolean morePlanned, PhaseStatus phase)
    {
        return request(TurnDecision.class, AiAction.EVALUATE_ANSWER, interview,
                InterviewPrompts.turnTask(followUpSpeaker, followUpAllowed, morePlanned, interview.getRoundType(),
                        phase), null, latestAnswered(interview));
    }

    public FinalEvaluation finalEvaluation(Interview interview)
    {
        return request(FinalEvaluation.class, AiAction.EVALUATE_INTERVIEW, interview,
                InterviewPrompts.finalTask(interview));
    }

    /**
     * A model answer and reading list for one planned question of an ended interview. {@code outcome} is
     * "answered", "skipped" or "not reached".
     */
    public StudyGuide studyGuide(Interview interview, InterviewQuestion question, String outcome)
    {
        return studyGuideCall(interview, InterviewPrompts.studyGuideTask(
                question.getPosition(), question.getTopic(), InterviewPrompts.questionText(question), outcome),
                question, null);
    }

    /**
     * The same for a follow-up: {@code number} is its 1-based index among the follow-ups to its planned question.
     * {@code outcome} is "answered" or "skipped".
     */
    public StudyGuide followUpStudyGuide(Interview interview, InterviewTurn followUp, int number, String outcome)
    {
        InterviewQuestion question = followUp.getPlannedQuestion();
        return studyGuideCall(interview, InterviewPrompts.followUpStudyGuideTask(
                question.getPosition(), question.getTopic(), number, followUp.getQuestion(), outcome),
                question, followUp);
    }

    private StudyGuide studyGuideCall(Interview interview, String task, InterviewQuestion question,
            InterviewTurn turn)
    {
        StudyGuide guide = request(StudyGuide.class, AiAction.WRITE_STUDY_GUIDE, interview, task, question, turn);
        if (guide.modelAnswer() == null || guide.modelAnswer().isBlank())
        {
            throw new AiResponseException("The AI returned no model answer. Please try again.");
        }
        return guide;
    }

    private <T> T request(Class<T> type, AiAction action, Interview interview, String taskText)
    {
        return request(type, action, interview, taskText, null, null);
    }

    /**
     * One call with the interview's full context; its usage is added to the interview's totals, which persist with
     * the rest of the request's changes (and roll back with them if the request fails), and recorded for billing
     * against the interview and, when given, the planned question and turn it is about (which stays if it fails).
     */
    private <T> T request(Class<T> type, AiAction action, Interview interview, String taskText,
            InterviewQuestion question, InterviewTurn turn)
    {
        List<AiContent> content = content(interview, interview.maxFollowUps(props.maxFollowUps()), taskText,
                ContextUse.of(action));
        String label = type.getSimpleName()
                + (interview.getId() == null ? " for a new interview" : " for interview " + interview.getId());
        AiResult<T> result = AiUsageContext.with(AiUsageContext.Tag.interview(interview, question, turn),
                () -> provider.structured(type, action, InterviewPrompts.SYSTEM, content, label));
        interview.recordAiUsage(result.usage());
        return result.value();
    }

    /** The answer being scored: the last answered turn (the next question isn't asked until it is scored). */
    private static InterviewTurn latestAnswered(Interview interview)
    {
        List<InterviewTurn> turns = interview.getTurns();
        for (int i = turns.size() - 1; i >= 0; i--)
        {
            if (turns.get(i).isAnswered())
            {
                return turns.get(i);
            }
        }
        return null;
    }

    /** How a call uses the interview's context, which decides what is cached and how boards are shown. */
    enum ContextUse
    {
        /**
         * Deciding a turn, many times per interview: the turn rules join the cached setup, and every board stays with
         * the answer it came with, so a new board doesn't re-cache the transcript.
         */
        TURN,
        /**
         * Made once per interview and never read back from the cache (planning, choosing the panel, the final
         * report): no cache breakpoints, since a cache write costs more than plain input. Latest board only.
         */
        ONCE,
        /** Everything else (study guides, coding problem write-ups): cached, latest board per question. */
        CACHED;

        static ContextUse of(AiAction action)
        {
            return switch (action)
            {
                case EVALUATE_ANSWER -> TURN;
                case PLAN_QUESTIONS, CHOOSE_PANEL, EVALUATE_INTERVIEW -> ONCE;
                case WRITE_STUDY_GUIDE, WRITE_CODING_PROBLEMS, ASSISTANT_CHAT, READ_RESUME, LIST_SPEECH_TERMS -> CACHED;
            };
        }
    }

    /** A cached call that isn't a turn: see {@link #content(Interview, int, String, ContextUse)}. */
    static List<AiContent> content(Interview interview, int maxFollowUps, String taskText)
    {
        return content(interview, maxFollowUps, taskText, ContextUse.CACHED);
    }

    /**
     * The user message: resume, setup (cache breakpoint; for a turn, followed by the turn rules), the transcript one
     * block per turn with the candidate's whiteboard images in place (cache breakpoint on the last turn), then the
     * transcript's closing tag and the task. Prompt caching matches prefixes at block boundaries, so a turn must be
     * the same block in the next request: that request then reads the resume, setup and every earlier turn from the
     * cache (Anthropic looks back about 20 blocks for a cached boundary) and pays full price only for what is new. The
     * task always differs, so it comes after the last breakpoint. A {@link ContextUse#ONCE} call has no breakpoints.
     */
    static List<AiContent> content(Interview interview, int maxFollowUps, String taskText, ContextUse use)
    {
        boolean cached = use != ContextUse.ONCE;
        List<AiContent> content = new ArrayList<>();
        content.add(resume(interview));
        String setup = InterviewPrompts.setup(interview, interview.mainQuestions(), maxFollowUps);
        if (use == ContextUse.TURN)
        {
            setup += "\n\n" + InterviewPrompts.turnRules(interview.getRoundType());
        }
        content.add(new AiContent.Text(setup, cached));
        StringBuilder text = new StringBuilder();
        int lastTurnBlock = -1;
        for (InterviewPrompts.Part part : InterviewPrompts.transcriptParts(interview.getTurns(),
                interview.hasIntroduction(), use == ContextUse.TURN))
        {
            switch (part)
            {
                case InterviewPrompts.Text(String t) -> text.append(t);
                case InterviewPrompts.Image(var board) ->
                {
                    flush(content, text);
                    content.add(new AiContent.Image(board.getPng()));
                }
                case InterviewPrompts.TurnEnd() ->
                {
                    flush(content, text);
                    lastTurnBlock = content.size() - 1;
                }
            }
        }
        if (cached && lastTurnBlock >= 0 && content.get(lastTurnBlock) instanceof AiContent.Text(String t, boolean ignored))
        {
            content.set(lastTurnBlock, new AiContent.Text(t, true));
        }
        content.add(new AiContent.Text(text + "\n\n" + taskText));
        return content;
    }

    private static void flush(List<AiContent> content, StringBuilder text)
    {
        if (!text.isEmpty())
        {
            content.add(new AiContent.Text(text.toString()));
            text.setLength(0);
        }
    }

    /**
     * The resume as text: the candidate's AI-read text copied when the interview started. Interviews from before
     * candidates send the file: a PDF's extracted text costs far fewer tokens than the PDF (pages are read as images
     * too) and is the same on every call. A PDF with too little text (scanned) is sent as the PDF.
     */
    static AiContent resume(Interview interview)
    {
        if (interview.getResumeText() != null)
        {
            return new AiContent.Document(RESUME_TITLE, interview.getResumeText().getBytes(StandardCharsets.UTF_8),
                    false);
        }
        byte[] data = interview.getResumeData();
        if (interview.isPdfResume())
        {
            String text = PdfText.usableText(data);
            if (text == null)
            {
                return new AiContent.Document(RESUME_TITLE, data, true);
            }
            data = text.getBytes(StandardCharsets.UTF_8);
        }
        return new AiContent.Document(RESUME_TITLE, data, false);
    }

    private static String randomIntroductionAngle()
    {
        List<String> angles = InterviewPrompts.INTRODUCTION_ANGLES;
        return angles.get(ThreadLocalRandom.current().nextInt(angles.size()));
    }
}
