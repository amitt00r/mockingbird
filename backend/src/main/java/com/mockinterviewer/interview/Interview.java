package com.mockinterviewer.interview;

import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.interviewer.Interviewer;
import jakarta.persistence.Basic;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Transient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One mock interview session. Completed and abandoned sessions make up the "past interviews" history. */
@Entity
public class Interview
{

    public static final int DEFAULT_ANSWER_PAUSE_SECONDS = 10;
    public static final int MIN_ANSWER_PAUSE_SECONDS = 3;
    public static final int MAX_ANSWER_PAUSE_SECONDS = 60;

    /** Main questions (introduction excluded) a standard round may be set up with; see {@link RoundType}. */
    public static final int MIN_QUESTIONS = RoundType.STANDARD.format().minQuestions();
    public static final int MAX_QUESTIONS = RoundType.STANDARD.format().maxQuestions();

    /** Problems in a coding (DSA) round: 2 by default, as in most real ones. */
    public static final int DEFAULT_CODING_PROBLEMS = RoundType.CODING.format().defaultQuestions();
    public static final int MAX_CODING_PROBLEMS = RoundType.CODING.format().maxQuestions();

    /**
     * A coding problem gets as many follow-ups as the AI judges it needs (clarifications, hints, edge cases,
     * complexity, a faster version); this only stops a runaway discussion.
     */
    public static final int CODING_FOLLOW_UP_LIMIT = RoundType.CODING.format().followUpCap();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Who took it; every interview belongs to one (null only on rows from before candidates, until the startup
     * backfill links them). Eager: lists and reports show the name after the transaction.
     */
    @ManyToOne
    private Candidate candidate;

    /** The name as given when the interview started; the candidate's current name is shown when there is one. */
    @Column(nullable = false)
    private String candidateName;
    private String targetRole;

    /** Optional job posting the candidate is preparing for; tailors questions and evaluation. */
    @Column(columnDefinition = "TEXT")
    private String jobDescription;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Company company;

    /** Optional name of the round being practised, e.g. "Round 2 - Backend deep dive". */
    @Column(length = 100)
    private String roundName;

    /** Optional brief for the round: what it covers and how it is run. */
    @Column(columnDefinition = "TEXT")
    private String roundDescription;

    /**
     * Optional topics the round is restricted to, in priority order (catalog names where they match). When set,
     * every main question after the introduction is about one of them; see {@code InterviewService.slotTopics}.
     */
    @ElementCollection
    @CollectionTable(name = "interview_focus_topic", joinColumns = @JoinColumn(name = "interview_id"))
    @OrderColumn(name = "position")
    @Column(name = "topic", nullable = false, length = 60)
    private List<String> focusTopics = new ArrayList<>();
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InterviewMode mode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InterviewStatus status = InterviewStatus.IN_PROGRESS;

    /** Assigned interviewers; index order is the panel's speaking rotation for main questions. */
    @ManyToMany
    @JoinTable(name = "interview_interviewer")
    @OrderColumn(name = "position")
    private List<Interviewer> interviewers = new ArrayList<>();
    @OneToMany(mappedBy = "interview", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence")
    private List<InterviewTurn> turns = new ArrayList<>();

    /** The main questions, written up front at start; reattempts copy it. */
    @OneToMany(mappedBy = "interview", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<InterviewQuestion> plan = new ArrayList<>();

    /**
     * For a reattempt, the original interview whose plan it copies; null for an original. Always the original,
     * never another reattempt.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    private Interview retakeOf;

    /** For an original, its reattempts (read-only side of {@code retakeOf}); always empty for a reattempt. */
    @OneToMany(mappedBy = "retakeOf")
    private List<Interview> retakes = new ArrayList<>();

    /**
     * Main questions this interview was set up to ask (introduction included; follow-ups never count). Fixed at
     * creation so it doesn't shift if {@code app.ai.max-questions} changes later. Null only on rows that predate it.
     */
    private Integer plannedQuestions;

    /**
     * Hands-free answering: seconds of silence before the room submits what the candidate said. Short pauses train
     * continuous speaking. Nullable so ddl-auto can add it; null means {@link #DEFAULT_ANSWER_PAUSE_SECONDS}.
     */
    private Integer answerPauseSeconds;

    /** Null on rows that predate round types (treated as {@link RoundType#STANDARD}). */
    @Enumerated(EnumType.STRING)
    private RoundType roundType;

    /**
     * Whether slot 1 is the candidate's introduction. Null on rows that predate the option (they all had one);
     * the plan itself tells too, but prompts need it before the plan is written.
     */
    private Boolean introduction;

    /** 1 for an original, 2+ for reattempts. Null on rows created before reattempts existed (treated as 1). */
    private Integer attempt;
    private String resumeFileName;
    private String resumeContentType;
    @Basic(fetch = FetchType.LAZY)
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(length = 10 * 1024 * 1024)
    private byte[] resumeData;

    /**
     * The candidate's resume text (read by the AI when it was uploaded) as it was when this interview started, so a
     * later resume change doesn't change what this interview and its reattempts are about. Null on interviews from
     * before candidates, which send the file instead.
     */
    @Column(columnDefinition = "TEXT")
    private String resumeText;

    /** 0-100, set when the interview is completed. */
    private Integer overallScore;
    @Column(columnDefinition = "TEXT")
    private String summary;

    /** Newline-separated. */
    @Column(columnDefinition = "TEXT")
    private String strengths;

    /** Newline-separated. */
    @Column(columnDefinition = "TEXT")
    private String improvements;

    /** System design rounds: the evaluation by phase and the red flags; null for other rounds and until scored. */
    @Convert(converter = DesignReviewConverter.class)
    @Column(columnDefinition = "TEXT")
    private DesignReview designReview;

    /** Tokens the AI calls for this interview used; null until the first call (and on older rows). */
    @Embedded
    private AiUsageTotals aiUsage;

    /**
     * Ids of the usage records ({@code billing.AiUsageRecord}) written while this interview was being started, before
     * it had an id; {@code InterviewService.start} links them once it is saved.
     */
    @Transient
    private List<Long> unlinkedUsageRecords = new ArrayList<>();
    private Instant startedAt = Instant.now();
    private Instant completedAt;

    protected Interview()
    {
    }

    public Interview(String candidateName, String targetRole, String jobDescription, Company company,
            InterviewMode mode, List<Interviewer> interviewers, String resumeFileName, String resumeContentType,
            byte[] resumeData)
    {
        this.candidateName = candidateName;
        this.targetRole = targetRole;
        this.jobDescription = jobDescription;
        this.company = company;
        this.mode = mode;
        this.interviewers = new ArrayList<>(interviewers);
        this.resumeFileName = resumeFileName;
        this.resumeContentType = resumeContentType;
        this.resumeData = resumeData;
    }

    /** A new interview for {@code candidate}, with a copy of their resume and its text. */
    public Interview(Candidate candidate, String targetRole, String jobDescription, Company company,
            InterviewMode mode)
    {
        this(candidate.getName(), targetRole, jobDescription, company, mode, List.of(), candidate.getResumeFileName(),
                candidate.getResumeContentType(), candidate.getResumeData());
        this.candidate = candidate;
        this.resumeText = candidate.getResumeText();
    }

    /** Links an interview from before candidates to the candidate made for it (startup backfill). */
    public void belongTo(Candidate candidate)
    {
        this.candidate = candidate;
    }

    /** Seats the panel chosen for a new interview (lead first); before the plan is written. */
    public void assignPanel(List<Interviewer> panel)
    {
        this.interviewers = new ArrayList<>(panel);
    }

    /**
     * A new attempt at {@code original}: same candidate, company, panel, resume and plan, no turns yet. Uses
     * getters because {@code original} may be a lazy proxy (when reached through another attempt's
     * {@code retakeOf}).
     */
    public static Interview reattempt(Interview original, int attempt)
    {
        Interview copy = new Interview(original.getCandidateName(), original.getTargetRole(),
                original.getJobDescription(), original.getCompany(), original.getMode(), original.getInterviewers(),
                original.getResumeFileName(), original.getResumeContentType(), original.getResumeData());
        copy.defineRound(original.getRoundName(), original.getRoundDescription(), original.getFocusTopics());
        copy.candidate = original.getCandidate();
        copy.resumeText = original.getResumeText();
        copy.retakeOf = original;
        copy.attempt = attempt;
        copy.answerPauseSeconds = original.getAnswerPauseSeconds();
        copy.roundType = original.getRoundType();
        // Reattempts go straight into the questions: the introduction is not asked again.
        boolean dropIntro = original.hasIntroduction() && original.getPlan().size() > 1;
        copy.introduction = original.hasIntroduction() && !dropIntro;
        original.getPlan().stream().skip(dropIntro ? 1 : 0).forEach(q -> copy.plan(q.getAskedBy(), q.getTopic(),
                // A structured problem is posed by its spoken prompt (older rounds' text read the whole problem out).
                q.getProblem() != null && q.getProblem().spokenPrompt() != null ? q.getProblem().spokenPrompt() : q.getText(),
                q.isWhiteboard(), q.getCodeLanguage()).attachProblem(q.getProblem()).linkCatalog(q.getCatalogProblemId())
                .attachDesign(q.getDesign()).categorize(q.getCategories()));
        return copy;
    }

    /** Sets the round being practised; all parts optional. */
    public void defineRound(String name, String description, List<String> topics)
    {
        this.roundName = name;
        this.roundDescription = description;
        this.focusTopics = new ArrayList<>(topics == null ? List.of() : topics);
    }

    /**
     * Sets the round's type, how many main questions it has and whether it opens with the candidate's
     * introduction; before the plan is written (the prompts that write it read these).
     */
    public void defineFormat(RoundType roundType, int mainQuestions, boolean introduction)
    {
        this.roundType = roundType;
        this.introduction = introduction;
        this.plannedQuestions = mainQuestions + (introduction ? 1 : 0);
    }

    /** Main questions after the introduction (the whole plan when there is none). */
    public int mainQuestions()
    {
        return Math.max(0, getPlannedQuestions() - (hasIntroduction() ? 1 : 0));
    }

    /** How long the interview is meant to take: its main questions at the round type's time per question. */
    public int plannedMinutes()
    {
        return getRoundType().format().minutes(mainQuestions());
    }

    public boolean hasFocusTopics()
    {
        return !focusTopics.isEmpty();
    }

    /**
     * Appends a question to the plan. The planned count follows the plan but never shrinks, so legacy rows keep
     * the count they were set up with when their partial plan is backfilled.
     */
    public InterviewQuestion plan(Interviewer askedBy, String topic, String text)
    {
        return plan(askedBy, topic, text, false);
    }

    /** As above; {@code whiteboard} marks a question the candidate should sketch on the whiteboard. */
    public InterviewQuestion plan(Interviewer askedBy, String topic, String text, boolean whiteboard)
    {
        return plan(askedBy, topic, text, whiteboard, null);
    }

    /** As above; {@code code} marks a question answered in the code editor, in that language (null: not). */
    public InterviewQuestion plan(Interviewer askedBy, String topic, String text, boolean whiteboard,
            CodeLanguage code)
    {
        InterviewQuestion q = new InterviewQuestion(this, plan.size() + 1, askedBy, topic, text, whiteboard, code);
        plan.add(q);
        plannedQuestions = plannedQuestions == null ? plan.size() : Math.max(plannedQuestions, plan.size());
        return q;
    }

    /** Asks a planned question (a main turn). */
    public InterviewTurn ask(InterviewQuestion question)
    {
        InterviewTurn turn = addTurn(question, question.getAskedBy(), question.getText(), false,
                question.isWhiteboard(), question.getCodeLanguage());
        if (question.getDesign() != null)
        {
            turn.setPhase(DesignPhase.SCOPE);
        }
        return turn;
    }

    /** A system design follow-up, asked in {@code phase} of the problem being discussed. */
    public InterviewTurn askDesignFollowUp(Interviewer askedBy, String text, boolean whiteboard, DesignPhase phase)
    {
        InterviewTurn turn = askFollowUp(askedBy, text, whiteboard, null);
        turn.setPhase(phase);
        return turn;
    }

    /** Asks a follow-up on the planned question currently being discussed. */
    public InterviewTurn askFollowUp(Interviewer askedBy, String text)
    {
        return askFollowUp(askedBy, text, false);
    }

    /** As above; {@code whiteboard} asks the candidate to draw (or extend their drawing) on the whiteboard. */
    public InterviewTurn askFollowUp(Interviewer askedBy, String text, boolean whiteboard)
    {
        return askFollowUp(askedBy, text, whiteboard, null);
    }

    /** As above; {@code code} asks the candidate to write (or change) code in that language (null: not). */
    public InterviewTurn askFollowUp(Interviewer askedBy, String text, boolean whiteboard, CodeLanguage code)
    {
        return addTurn(currentQuestion().orElse(null), askedBy, text, true, whiteboard, code);
    }

    /** The planned question being discussed: the one the latest turn belongs to. */
    public Optional<InterviewQuestion> currentQuestion()
    {
        return turns.isEmpty() ? Optional.empty() : Optional.ofNullable(turns.getLast().getPlannedQuestion());
    }

    /** The next planned question after the current one, if any. */
    public Optional<InterviewQuestion> nextPlannedQuestion()
    {
        int next = currentQuestion().map(InterviewQuestion::getPosition).orElse(0);
        return next < plan.size() ? Optional.of(plan.get(next)) : Optional.empty();
    }

    public boolean isReattempt()
    {
        return retakeOf != null;
    }

    /** Ended (completed or abandoned) with a plan to replay; any reattempt's original qualifies. */
    public boolean canBeReattempted()
    {
        return isReattempt() || (status != InterviewStatus.IN_PROGRESS && !plan.isEmpty());
    }

    private InterviewTurn addTurn(InterviewQuestion question, Interviewer askedBy, String text, boolean followUp,
            boolean whiteboard, CodeLanguage code)
    {
        InterviewTurn turn = new InterviewTurn(this, question, askedBy, turns.size() + 1, text, followUp, whiteboard,
                code);
        turns.add(turn);
        return turn;
    }

    /** The question currently waiting for the candidate's answer, if any. */
    public Optional<InterviewTurn> pendingTurn()
    {
        if (turns.isEmpty())
        {
            return Optional.empty();
        }
        InterviewTurn last = turns.getLast();
        return last.isResolved() || last.isDropped() ? Optional.empty() : Optional.of(last);
    }

    /** Ending the interview: the waiting turn is kept (as dropped) but never answered or scored. */
    public void dropPendingTurn()
    {
        pendingTurn().ifPresent(InterviewTurn::drop);
    }

    /** Main questions the candidate actually answered; follow-ups and skips don't count. */
    public int attemptedQuestions()
    {
        return (int) turns.stream().filter(t -> !t.isFollowUp() && t.isAnswered()).count();
    }

    /** Main questions answered, the introduction left out (follow-ups and skips never count). */
    public int answeredMainQuestions()
    {
        InterviewQuestion intro = hasIntroduction() && !plan.isEmpty() ? plan.getFirst() : null;
        return (int) turns.stream()
                .filter(t -> !t.isFollowUp() && t.isAnswered() && (intro == null || t.getPlannedQuestion() != intro))
                .count();
    }

    public int skippedQuestions()
    {
        return (int) turns.stream().filter(t -> !t.isFollowUp() && t.isSkipped()).count();
    }

    /** Follow-ups asked since the most recent main question. */
    public int followUpsOnCurrentQuestion()
    {
        int count = 0;
        for (int i = turns.size() - 1; i >= 0 && turns.get(i).isFollowUp(); i--)
        {
            count++;
        }
        return count;
    }

    /** Total time spent answering and skipping, from the per-question timings that were recorded. */
    public int answeringSeconds()
    {
        return turns.stream().map(InterviewTurn::getResponseSeconds).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).sum();
    }

    /** Wall-clock length of the session, start to finish; null while it is still in progress. */
    public Long durationSeconds()
    {
        return completedAt == null ? null : Duration.between(startedAt, completedAt).toSeconds();
    }

    public boolean hasAnsweredTurns()
    {
        return turns.stream().anyMatch(InterviewTurn::isAnswered);
    }

    /**
     * A question's score for its whole discussion (0-10): its overall score; interviews scored before overall scores
     * existed fall back to the main answer's score (0 when skipped). Null when the question was never reached.
     * The dashboard and the report's scores by topic both use it.
     */
    public Integer questionScore(InterviewQuestion q)
    {
        if (q.getOverallScore() != null)
        {
            return q.getOverallScore();
        }
        return turns.stream()
                .filter(t -> !t.isFollowUp() && t.getPlannedQuestion() == q && t.isResolved())
                .map(t -> t.isSkipped() ? Integer.valueOf(0) : t.getScore())
                .filter(Objects::nonNull)
                .reduce((first, last) -> last)
                .orElse(null);
    }

    /** Whether a question was skipped without ever being answered. */
    public boolean questionSkipped(InterviewQuestion q)
    {
        boolean answered = turns.stream().anyMatch(t -> t.getPlannedQuestion() == q && t.isAnswered());
        return !answered && turns.stream().anyMatch(t -> !t.isFollowUp() && t.getPlannedQuestion() == q
                && t.isSkipped());
    }

    /** The plan's main questions: every planned question after the introduction. */
    public List<InterviewQuestion> mainPlan()
    {
        return hasIntroduction() && !plan.isEmpty() ? plan.subList(1, plan.size()) : plan;
    }

    /**
     * This attempt's total (0-100) from its own main questions' overall scores: their average, with skipped and
     * unreached questions counting as 0. The introduction is scored but left out of the total. Earlier attempts never
     * count here; {@link #scoreAcrossAttempts} combines them.
     */
    public int scoreFromQuestions()
    {
        List<InterviewQuestion> main = mainPlan();
        if (main.isEmpty())
        {
            return 0;
        }
        int sum = main.stream().mapToInt(q -> Objects.requireNonNullElse(q.getOverallScore(), 0)).sum();
        return (int) Math.round(sum * 10.0 / main.size());
    }

    /** Whether the final evaluation scored this attempt's questions (older rows keep the AI's own total instead). */
    public boolean hasQuestionScores()
    {
        return mainPlan().stream().anyMatch(q -> q.getOverallScore() != null);
    }

    /**
     * The overall score (0-100) of an interview and its reattempts together: each main question's best overall score
     * over the completed attempts (matched by main-question number; skipped or unreached count as 0), averaged, so a
     * question done well once keeps its score. Older attempts without question scores count with their own total.
     * Null unless at least two attempts are completed: one attempt's total is just its own score.
     */
    public static Integer scoreAcrossAttempts(List<Interview> attempts)
    {
        List<Interview> completed = attempts.stream().filter(a -> a.getStatus() == InterviewStatus.COMPLETED
                && a.getOverallScore() != null).toList();
        if (completed.size() < 2)
        {
            return null;
        }
        int legacyBest = completed.stream().filter(a -> !a.hasQuestionScores())
                .mapToInt(Interview::getOverallScore).max().orElse(0);
        List<List<InterviewQuestion>> plans = completed.stream().filter(Interview::hasQuestionScores)
                .map(Interview::mainPlan).toList();
        int questions = plans.stream().mapToInt(List::size).max().orElse(0);
        if (questions == 0)
        {
            return legacyBest;
        }
        int sum = 0;
        for (int n = 0; n < questions; n++)
        {
            int number = n;
            sum += plans.stream().filter(p -> number < p.size())
                    .mapToInt(p -> Objects.requireNonNullElse(p.get(number).getOverallScore(), 0)).max().orElse(0);
        }
        return Math.max(legacyBest, (int) Math.round(sum * 10.0 / questions));
    }

    /** Recomputes a completed attempt's stored total from its own question scores; true when it changed. */
    public boolean rescoreFromQuestions()
    {
        if (status != InterviewStatus.COMPLETED || !hasQuestionScores())
        {
            return false;
        }
        int own = scoreFromQuestions();
        if (Objects.equals(overallScore, own))
        {
            return false;
        }
        overallScore = own;
        return true;
    }

    public void complete(int overallScore, String summary, List<String> strengths, List<String> improvements)
    {
        this.status = InterviewStatus.COMPLETED;
        this.overallScore = overallScore;
        this.summary = summary;
        this.strengths = String.join("\n", strengths);
        this.improvements = String.join("\n", improvements);
        this.completedAt = Instant.now();
    }

    public void abandon()
    {
        this.status = InterviewStatus.ABANDONED;
        this.completedAt = Instant.now();
    }

    public boolean isPdfResume()
    {
        return "application/pdf".equals(resumeContentType);
    }

    public Long getId() { return id; }

    public String getCandidateName() { return candidate != null ? candidate.getName() : candidateName; }

    public Candidate getCandidate() { return candidate; }

    /** The candidate's id, null on rows not yet linked to one. */
    public Long getCandidateId() { return candidate == null ? null : candidate.getId(); }

    public String getResumeText() { return resumeText; }

    public String getTargetRole() { return targetRole; }

    public String getJobDescription() { return jobDescription; }

    public Company getCompany() { return company; }

    public String getRoundName() { return roundName; }

    public String getRoundDescription() { return roundDescription; }

    public int getAnswerPauseSeconds()
    {
        return answerPauseSeconds == null ? DEFAULT_ANSWER_PAUSE_SECONDS : answerPauseSeconds;
    }

    public void setAnswerPauseSeconds(Integer seconds) { this.answerPauseSeconds = seconds; }

    public List<String> getFocusTopics() { return focusTopics; }

    public RoundType getRoundType() { return roundType == null ? RoundType.STANDARD : roundType; }

    public boolean isCodingRound() { return getRoundType() == RoundType.CODING; }

    public RoundType.RoundFormat format() { return getRoundType().format(); }

    public boolean hasIntroduction() { return introduction == null || introduction; }

    /**
     * Follow-ups allowed per main question: the configured maximum, except in a round type whose follow-ups are
     * open-ended (coding), where the AI decides and only the type's cap applies.
     */
    public int maxFollowUps(int configured)
    {
        return format().maxFollowUps(configured);
    }

    public InterviewMode getMode() { return mode; }

    public InterviewStatus getStatus() { return status; }

    public List<Interviewer> getInterviewers() { return interviewers; }

    public List<InterviewTurn> getTurns() { return turns; }

    public List<InterviewQuestion> getPlan() { return plan; }

    public String getResumeFileName() { return resumeFileName; }

    public String getResumeContentType() { return resumeContentType; }

    public byte[] getResumeData() { return resumeData; }

    public Integer getOverallScore() { return overallScore; }

    public String getSummary() { return summary; }

    public String getStrengths() { return strengths; }

    public String getImprovements() { return improvements; }

    public DesignReview getDesignReview() { return designReview; }

    public void recordDesignReview(DesignReview review)
    {
        this.designReview = review == null || review.isEmpty() ? null : review;
    }

    /** What every AI call for this interview has used so far. */
    public TokenUsage getAiUsage() { return aiUsage == null ? TokenUsage.NONE : aiUsage.toUsage(); }

    /** Adds one AI call's usage (called by {@code InterviewAi} after each call). */
    public void recordAiUsage(TokenUsage usage)
    {
        this.aiUsage = AiUsageTotals.of(getAiUsage().plus(usage));
    }

    public List<Long> getUnlinkedUsageRecords() { return unlinkedUsageRecords; }

    public Instant getStartedAt() { return startedAt; }

    public Instant getCompletedAt() { return completedAt; }

    public Interview getRetakeOf() { return retakeOf; }
    public List<Interview> getRetakes() { return retakes; }

    public int getAttempt() { return attempt == null ? 1 : attempt; }

    /**
     * The plan's size; legacy rows keep the count they were set up with, which can exceed their (backfilled)
     * plan because unasked questions were never written down then.
     */
    public int getPlannedQuestions()
    {
        return plannedQuestions != null ? Math.max(plannedQuestions, plan.size()) : plan.size();
    }
}
