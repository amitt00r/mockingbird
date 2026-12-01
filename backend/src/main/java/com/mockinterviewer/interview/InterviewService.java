package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodeEditor;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.ProblemTests;
import com.mockinterviewer.code.CodeResults.CaseResult;
import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeRunner;
import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.PhaseScore;
import com.mockinterviewer.ai.InterviewAi.PhaseStatus;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.QuestionScore;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.StudyTopic;
import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.common.BadRequestException;
import com.mockinterviewer.common.ConflictException;
import com.mockinterviewer.common.NotFoundException;
import com.mockinterviewer.common.ValidationException;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyService;
import com.mockinterviewer.config.AiProperties;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerService;
import com.mockinterviewer.problem.AttemptStatus;
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.problem.ProblemService.AttemptRecord;
import com.mockinterviewer.topic.TopicCatalog;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drives the interview state machine. Code owns the structure (who speaks, how many questions and follow-ups);
 * Claude owns the content (question wording, scores, feedback) and picks among the actions code allows.
 *
 * AI calls run inside the transaction on purpose: if Claude fails, nothing is persisted and the
 * candidate can simply retry the same request.
 */
@Service
@Transactional
public class InterviewService {

    private static final Logger log = LoggerFactory.getLogger(InterviewService.class);

    private static final long MAX_RESUME_BYTES = 10L * 1024 * 1024;
    private static final int MIN_RESUME_TEXT_CHARS = 50;
    private static final int MAX_NAME_CHARS = 100;
    private static final int MAX_ROLE_CHARS = 150;
    private static final int MIN_JOB_DESCRIPTION_CHARS = 50;
    private static final int MAX_JOB_DESCRIPTION_CHARS = 20_000;
    private static final int MAX_ROUND_NAME_CHARS = 100;
    private static final int MAX_ROUND_DESCRIPTION_CHARS = 2_000;

    private final InterviewRepository interviews;
    private final CompanyService companies;
    private final InterviewerService interviewers;
    private final InterviewerAssigner assigner;
    private final InterviewAi ai;
    private final AiProperties props;
    private final CodeRunner codeRunner;
    private final ProblemService problems;
    private final StandardRoundPlanner standardPlanner;
    private final CodingRoundPlanner codingPlanner;
    private final DesignRoundPlanner designPlanner;
    private final DesignService designs;

    public InterviewService(InterviewRepository interviews, CompanyService companies,
            InterviewerService interviewers, InterviewerAssigner assigner, InterviewAi ai, AiProperties props,
            CodeRunner codeRunner, ProblemService problems, StandardRoundPlanner standardPlanner,
            CodingRoundPlanner codingPlanner, DesignRoundPlanner designPlanner, DesignService designs) {
        this.standardPlanner = standardPlanner;
        this.codingPlanner = codingPlanner;
        this.designPlanner = designPlanner;
        this.designs = designs;
        this.interviews = interviews;
        this.companies = companies;
        this.interviewers = interviewers;
        this.assigner = assigner;
        this.ai = ai;
        this.props = props;
        this.codeRunner = codeRunner;
        this.problems = problems;
    }

    public record ResumeUpload(String fileName, String contentType, byte[] data) {
    }

    /** The round being practised; every part is optional. {@code topics} restricts the main questions. */
    public record RoundRequest(String name, String description, List<String> topics) {

        public static final RoundRequest NONE = new RoundRequest(null, null, List.of());
    }

    /**
     * How the interview is structured: the round type, how many main questions (introduction excluded; null = the
     * type's default, {@link RoundType.RoundFormat#defaultQuestions(int)}) and whether it opens with the candidate's introduction (null = no: interviews go straight into the
     * questions unless one is asked for). {@code problems} names catalog problems the candidate chose for a coding or
     * system design round ("URL shortener", "two-sum"); without any, the app picks them (on the focus topics, if any).
     */
    public record FormatRequest(RoundType type, Integer questions, Boolean introduction, List<String> problems) {

        public static final FormatRequest DEFAULT = new FormatRequest(null, null, null);

        public FormatRequest(RoundType type, Integer questions, Boolean introduction) {
            this(type, questions, introduction, List.of());
        }

        public FormatRequest {
            problems = problems == null ? List.of()
                    : problems.stream().filter(p -> p != null && !p.isBlank()).map(String::strip).toList();
        }
    }

    /**
     * Checks every input (reporting all problems at once), has the AI choose the interviewers and who asks each
     * slot from the full context ({@link InterviewAi#assignPanel}, kept legal by {@link InterviewerAssigner}), then
     * plan the whole interview: the introduction (unless turned off) plus the main questions, each, when the round
     * has focus topics, on one of them ({@link #slotTopics}). The plan is stored before the first question is
     * asked.
     */
    public Interview start(String candidateName, String targetRole, String jobDescription, Long companyId,
            InterviewMode mode, RoundRequest round, ResumeUpload resume) {
        return start(candidateName, targetRole, jobDescription, companyId, mode, round, resume, null);
    }

    /** As above, with the hands-free pause (seconds of silence before an answer is submitted; null = default). */
    public Interview start(String candidateName, String targetRole, String jobDescription, Long companyId,
            InterviewMode mode, RoundRequest round, ResumeUpload resume, Integer answerPauseSeconds) {
        return start(candidateName, targetRole, jobDescription, companyId, mode, round, FormatRequest.DEFAULT,
                resume, answerPauseSeconds);
    }

    /** As above, with the round type, the number of main questions and whether to ask for an introduction. */
    public Interview start(String candidateName, String targetRole, String jobDescription, Long companyId,
            InterviewMode mode, RoundRequest round, FormatRequest format, ResumeUpload resume,
            Integer answerPauseSeconds) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (format == null) {
            format = FormatRequest.DEFAULT;
        }
        RoundType roundType = format.type() == null ? RoundType.STANDARD : format.type();
        boolean introduction = Boolean.TRUE.equals(format.introduction());
        int questionCount = questionCount(roundType, format.questions(), errors);
        List<String> requestedProblems = requestedProblems(roundType, format, round, errors);
        if (format.questions() == null && !requestedProblems.isEmpty()) {
            // Chosen problems without a count: one main question each.
            questionCount = requestedProblems.size();
        }
        if (answerPauseSeconds != null && (answerPauseSeconds < Interview.MIN_ANSWER_PAUSE_SECONDS
                || answerPauseSeconds > Interview.MAX_ANSWER_PAUSE_SECONDS)) {
            errors.put("answerPauseSeconds", "Choose a pause between " + Interview.MIN_ANSWER_PAUSE_SECONDS + " and "
                    + Interview.MAX_ANSWER_PAUSE_SECONDS + " seconds.");
        }
        String name = blankToNull(candidateName);
        if (name == null) {
            errors.put("candidateName", "Enter your name.");
        } else if (name.length() > MAX_NAME_CHARS) {
            errors.put("candidateName", "Name must be " + MAX_NAME_CHARS + " characters or fewer.");
        }
        String role = blankToNull(targetRole);
        if (role != null && role.length() > MAX_ROLE_CHARS) {
            errors.put("targetRole", "Target role must be " + MAX_ROLE_CHARS + " characters or fewer.");
        }
        String jd = blankToNull(jobDescription);
        if (jd != null && jd.length() > MAX_JOB_DESCRIPTION_CHARS) {
            errors.put("jobDescription", "Job description must be " + MAX_JOB_DESCRIPTION_CHARS
                    + " characters or fewer.");
        } else if (jd != null && jd.length() < MIN_JOB_DESCRIPTION_CHARS) {
            errors.put("jobDescription", "That's too short to be a job description (at least "
                    + MIN_JOB_DESCRIPTION_CHARS + " characters). Paste the full posting or leave it empty.");
        }
        if (round == null) {
            round = RoundRequest.NONE;
        }
        String roundName = blankToNull(round.name());
        if (roundName != null && roundName.length() > MAX_ROUND_NAME_CHARS) {
            errors.put("roundName", "Round name must be " + MAX_ROUND_NAME_CHARS + " characters or fewer.");
        }
        String roundDescription = blankToNull(round.description());
        if (roundDescription != null && roundDescription.length() > MAX_ROUND_DESCRIPTION_CHARS) {
            errors.put("roundDescription", "Round description must be " + MAX_ROUND_DESCRIPTION_CHARS
                    + " characters or fewer.");
        }
        List<String> topics = focusTopics(round.topics(), questionCount, errors);
        if (mode == null) {
            errors.put("mode", "Choose one-on-one or panel.");
        }
        Company company = companies.findById(companyId).orElse(null);
        if (companyId == null) {
            errors.put("companyId", "Choose a company.");
        } else if (company == null) {
            errors.put("companyId", "That company no longer exists. Choose another.");
        } else {
            long available = interviewers.countForCompany(companyId);
            if (available == 0) {
                errors.put("companyId", company.getName() + " has no interviewers yet. Add one on its company page.");
            } else if (mode == InterviewMode.PANEL && available < 2) {
                errors.put("companyId", company.getName() + " has only one interviewer, but a panel needs at "
                        + "least 2. Add another, or choose one-on-one.");
            }
        }
        String contentType = checkResume(resume, errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        Interview interview = new Interview(name, role, jd, company, mode, List.of(), resume.fileName(), contentType,
                resume.data());
        interview.defineRound(roundName, roundDescription, topics);
        interview.setAnswerPauseSeconds(answerPauseSeconds);
        interview.defineFormat(roundType, questionCount, introduction);
        // Slot 1 is the introduction, if asked for; with focus topics, each main question covers one of them.
        List<String> slotTopics = slotTopics(topics, questionCount);
        int intro = introduction ? 1 : 0;
        int slotCount = questionCount + intro;

        // The AI picks the panel and who asks each slot from the full context; the assigner keeps it legal.
        List<Interviewer> roster = interviewers.forCompany(companyId);
        // A round planned from a catalog picks its panel in code too (random, in rotation): no AI call.
        PanelAssignment choice = roster.size() > 1 && roundType.format().planning() == RoundType.Planning.AI
                ? ai.assignPanel(interview, roster, assigner.panelSize(mode, roster.size()), slotTopics)
                : null;
        if (choice != null) {
            log.debug("Panel choice for {} at {}: {}", name, company.getName(), choice.reasoning());
        }
        InterviewerAssigner.Assignment assignment = assigner.resolve(choice, roster, mode, slotCount, introduction);
        List<Interviewer> panel = assignment.panel();
        interview.assignPanel(panel);
        List<PlanSlot> slots = new ArrayList<>();
        for (int i = 0; i < slotCount; i++) {
            boolean introSlot = introduction && i == 0;
            slots.add(new PlanSlot(assignment.askers().get(i),
                    introSlot || slotTopics.isEmpty() ? null : slotTopics.get(i - intro)));
        }
        plannerFor(roundType).plan(interview, slots, introduction, requestedProblems);
        interview.ask(interview.getPlan().getFirst());
        Interview saved = interviews.save(interview);
        log.info("Interview {} started: {}, {} {} with {}, {} questions planned ({}), round {}, topics {}",
                saved.getId(), company.getName(), roundType, mode, panel.stream().map(Interviewer::getName).toList(),
                saved.getPlan().size(), introduction ? "with introduction" : "no introduction",
                roundName == null ? "unnamed" : '"' + roundName + '"', topics);
        return initialised(saved);
    }

    /**
     * The catalog problems (by slug) the candidate chose for a round planned from a catalog: one system design
     * problem (by title, alias or close to one), or up to the round's count of coding problems (by slug or title).
     * The candidate either chooses problems or leaves them to the app (optionally on focus topics), never both.
     * Problems that can't be found, too many, or problems for a round that takes none are reported in
     * {@code errors}.
     */
    private List<String> requestedProblems(RoundType type, FormatRequest format, RoundRequest round,
            Map<String, String> errors) {
        if (format.problems().isEmpty()) {
            return List.of();
        }
        int max = format.questions() == null ? type.format().maxQuestions()
                : Math.min(format.questions(), type.format().maxQuestions());
        if (type.format().planning() != RoundType.Planning.CATALOG) {
            errors.put("problems", "Only coding and system design rounds take problems from the catalog.");
            return List.of();
        }
        if (format.problems().size() > max) {
            errors.put("problems", max == 1 ? "A " + type.format().label() + " interview has one problem. Choose one."
                    : "Choose at most " + max + " problems for this round.");
            return List.of();
        }
        if (round != null && round.topics() != null && round.topics().stream().anyMatch(t -> t != null && !t.isBlank())) {
            errors.put("problems", "Choose problems or topics to pick them on, not both.");
            return List.of();
        }
        return switch (type) {
            case STANDARD -> List.of();
            case SYSTEM_DESIGN -> {
                DesignService.Resolution found = designs.resolve(format.problems());
                if (!found.unknown().isEmpty()) {
                    DesignService.Unknown u = found.unknown().getFirst();
                    errors.put("problems", "There's no system design problem called \"" + u.name()
                            + "\" in the catalog." + (u.suggestions().isEmpty() ? ""
                                    : " Closest: " + String.join(", ", u.suggestions()) + "."));
                    yield List.of();
                }
                yield found.found().stream().map(DesignProblem::slug).toList();
            }
            case CODING -> {
                ProblemService.Resolution found = problems.resolve(format.problems());
                if (!found.unknown().isEmpty()) {
                    errors.put("problems", "There's no coding problem called \"" + found.unknown().getFirst()
                            + "\" in the catalog.");
                    yield List.of();
                }
                yield found.slugs();
            }
        };
    }

    /** Who writes a round type's plan; a new type does not compile until it is given one here. */
    private RoundPlanner plannerFor(RoundType type) {
        return switch (type) {
            case STANDARD -> standardPlanner;
            case CODING -> codingPlanner;
            case SYSTEM_DESIGN -> designPlanner;
        };
    }

    /**
     * Stores how the candidate did on each catalog problem of an ended interview (originals and reattempts), for
     * future problem picks: answered, skipped or not reached, the overall score, the last submitted code's tests,
     * follow-ups and time.
     */
    private void recordAttempts(Interview interview) {
        List<AttemptRecord> records = new ArrayList<>();
        Instant at = interview.getCompletedAt() != null ? interview.getCompletedAt() : Instant.now();
        for (InterviewQuestion q : interview.getPlan()) {
            if (q.getCatalogProblemId() == null) {
                continue;
            }
            List<InterviewTurn> turns = interview.getTurns().stream()
                    .filter(t -> t.getPlannedQuestion() == q && !t.isDropped()).toList();
            InterviewTurn main = turns.stream().filter(t -> !t.isFollowUp()).findFirst().orElse(null);
            AttemptStatus status = main == null || !main.isResolved() ? AttemptStatus.NOT_REACHED
                    : main.isSkipped() ? AttemptStatus.SKIPPED : AttemptStatus.ANSWERED;
            Integer score = switch (status) {
                case SKIPPED -> 0;
                case ANSWERED -> q.getOverallScore();
                case NOT_REACHED -> null;
            };
            TurnCode lastTested = null;
            CodeLanguage language = null;
            for (InterviewTurn t : turns) {
                TurnCode code = t.getCode();
                if (code != null) {
                    language = code.getLanguage();
                    if (code.getTestsTotal() != null) {
                        lastTested = code;
                    }
                }
            }
            int followUps = (int) turns.stream().filter(t -> t.isFollowUp() && t.isResolved()).count();
            List<Integer> times = turns.stream().map(InterviewTurn::getResponseSeconds).filter(x -> x != null).toList();
            records.add(new AttemptRecord(q.getCatalogProblemId(), interview.getId(), q.getId(),
                    interview.getCandidateName(), language, status, score,
                    lastTested == null ? null : lastTested.getTestsPassed(),
                    lastTested == null ? null : lastTested.getTestsTotal(), followUps,
                    times.isEmpty() ? null : times.stream().mapToInt(Integer::intValue).sum(), at));
        }
        problems.recordAttempts(interview.getId(), records);
        recordDesignAttempts(interview, at);
    }

    /** As above for a system design round's catalog problems, so they don't come up again too soon. */
    private void recordDesignAttempts(Interview interview, Instant at) {
        List<DesignService.AttemptRecord> records = new ArrayList<>();
        for (InterviewQuestion q : interview.getPlan()) {
            if (q.getDesign() == null || q.getDesign().slug() == null) {
                continue;
            }
            InterviewTurn main = interview.getTurns().stream()
                    .filter(t -> t.getPlannedQuestion() == q && !t.isDropped() && !t.isFollowUp())
                    .findFirst().orElse(null);
            AttemptStatus status = main == null || !main.isResolved() ? AttemptStatus.NOT_REACHED
                    : main.isSkipped() ? AttemptStatus.SKIPPED : AttemptStatus.ANSWERED;
            Integer score = switch (status) {
                case SKIPPED -> 0;
                case ANSWERED -> q.getOverallScore();
                case NOT_REACHED -> null;
            };
            records.add(new DesignService.AttemptRecord(q.getDesign().slug(), interview.getCandidateName(), status,
                    score));
        }
        designs.recordAttempts(interview.getId(), at, records);
    }

    /** Name and resume from the most recent interview: the defaults the assistant uses to start a new one. */
    public record LatestProfile(String candidateName, String targetRole, ResumeUpload resume) {
    }

    @Transactional(readOnly = true)
    public Optional<LatestProfile> latestProfile() {
        return interviews.findFirstByOrderByStartedAtDesc().map(i -> new LatestProfile(i.getCandidateName(),
                i.getTargetRole(), new ResumeUpload(i.getResumeFileName(), i.getResumeContentType(), i.getResumeData())));
    }

    /** A resume as used by one interview, for the assistant's resume tools. */
    public record UsedResume(Long interviewId, String candidateName, String targetRole, String company,
            java.time.Instant startedAt, ResumeUpload resume) {
    }

    /** The resume an interview used: {@code interviewId}'s, or the most recent interview's when null. */
    @Transactional(readOnly = true)
    public Optional<UsedResume> resumeOf(Long interviewId) {
        Optional<Interview> found = interviewId == null ? interviews.findFirstByOrderByStartedAtDesc()
                : interviews.findById(interviewId);
        return found.map(InterviewService::usedResume);
    }

    /** Every interview's resume, newest interview first (callers group identical files). */
    @Transactional(readOnly = true)
    public List<UsedResume> usedResumes() {
        return interviews.findAllByOrderByStartedAtDesc().stream().map(InterviewService::usedResume).toList();
    }

    private static UsedResume usedResume(Interview i) {
        return new UsedResume(i.getId(), i.getCandidateName(), i.getTargetRole(), i.getCompany().getName(),
                i.getStartedAt(), new ResumeUpload(i.getResumeFileName(), i.getResumeContentType(), i.getResumeData()));
    }

    @Transactional(readOnly = true)
    public Interview get(Long id) {
        return initialised(find(id));
    }

    @Transactional(readOnly = true)
    public List<Interview> list(List<InterviewStatus> statuses) {
        List<Interview> found = interviews.findByStatusIn(statuses);
        // The summaries count turns and the plan; load them while the session is open.
        found.forEach(i -> {
            Hibernate.initialize(i.getTurns());
            Hibernate.initialize(i.getPlan());
            Hibernate.initialize(i.getFocusTopics());
        });
        return found;
    }

    /**
     * Records the answer, then Claude scores it and either probes it with a follow-up or moves on; the next main
     * question always comes from the plan.
     */
    public Interview answer(Long id, String answerText, Integer responseSeconds) {
        return answer(id, answerText, responseSeconds, null);
    }

    /** The whiteboard as drawn when the answer was submitted: PNG bytes, Excalidraw scene JSON and a text outline. */
    public record WhiteboardUpload(byte[] png, String scene, String outline) {
    }

    /**
     * As above, with the candidate's whiteboard (null if they didn't draw). With a drawing the spoken or typed
     * answer may be empty: the board is the answer.
     */
    public Interview answer(Long id, String answerText, Integer responseSeconds, WhiteboardUpload whiteboard) {
        return answer(id, answerText, responseSeconds, whiteboard, null);
    }

    /** The code editor's contents when the answer was submitted. */
    public record CodeUpload(CodeLanguage language, String source) {
    }

    /**
     * An answer. {@code turnId} is the waiting turn it answers, as the client saw it (null: whatever is waiting); it
     * makes the request safe to repeat (see {@link #answer(Long, AnswerCommand)}). With a {@code whiteboard} or
     * {@code code} the spoken or typed {@code text} may be empty.
     */
    public record AnswerCommand(Long turnId, String text, Integer responseSeconds, WhiteboardUpload whiteboard,
            CodeUpload code) {
    }

    /**
     * As above, with the candidate's code (null if they wrote none). With a drawing or code the spoken or typed
     * answer may be empty.
     */
    public Interview answer(Long id, String answerText, Integer responseSeconds, WhiteboardUpload whiteboard,
            CodeUpload codeUpload) {
        return answer(id, new AnswerCommand(null, answerText, responseSeconds, whiteboard, codeUpload));
    }

    /**
     * Records an answer and moves the interview on (scored by the AI: a follow-up, the next question or the end).
     * The interview is locked for the whole request, AI call included, so a second request for it fails rather than
     * being applied to what this one leaves. A request naming a turn that is already answered with the same text is
     * a repeat (a retried POST whose response was lost) and returns the interview as it stands.
     */
    public Interview answer(Long id, AnswerCommand command) {
        Interview interview = lock(id);
        TurnWhiteboard board = whiteboard(command.whiteboard());
        TurnCode code = code(command.code());
        String text = answerText(command.text(), board, code);
        Optional<Interview> repeat = repeated(interview, command.turnId(),
                t -> t.isAnswered() && text.equals(t.getAnswer()));
        if (repeat.isPresent()) {
            return repeat.get();
        }
        requireInProgress(interview);
        InterviewTurn current = interview.pendingTurn()
                .orElseThrow(() -> new BadRequestException("There is no question waiting for an answer."));
        current.recordAnswer(text, command.responseSeconds(), board, code);
        runTestsOnSubmit(current, code);
        List<String> rechecked = recheckOnSubmit(interview, current, code);

        boolean followUpAllowed = interview.followUpsOnCurrentQuestion() < interview.maxFollowUps(props.maxFollowUps());
        Optional<InterviewQuestion> next = interview.nextPlannedQuestion();
        // Follow-ups come from whoever asked the planned question being discussed.
        Interviewer followUpSpeaker = interview.currentQuestion().map(InterviewQuestion::getAskedBy)
                .orElse(current.getAskedBy());

        if (current.getPlannedQuestion() != null && current.getPlannedQuestion().getDesign() != null) {
            answerDesign(interview, current, followUpSpeaker, followUpAllowed, next);
            return initialised(interview);
        }

        Optional<InterviewTurn> checkable = checkableCode(interview, current);
        TurnDecision decision = ai.nextTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(),
                checkable.isPresent());
        if (checkable.isPresent() && !decision.inputsToCheck().isEmpty()) {
            // The interviewer wants to see what the code does on some inputs before replying: run them, then let
            // it decide again with the real outputs in the transcript instead of its guess.
            TurnCode latest = checkable.get().getCode();
            CodingProblem problem = current.getPlannedQuestion().getProblem();
            List<String> inputs = new ArrayList<>(rechecked);
            codeRunner.usableInputs(problem, decision.inputsToCheck()).stream()
                    .filter(i -> !inputs.contains(i)).forEach(inputs::add);
            List<CaseResult> checks = inputs.size() > rechecked.size()
                    ? codeRunner.check(problem, latest.getLanguage(), latest.getSource(), inputs, inputs.size())
                    : List.of();
            if (!checks.isEmpty()) {
                current.recordCodeChecks(inputs, checks);
                decision = ai.nextTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(), false);
            }
        }
        current.recordEvaluation(clamp(decision.score(), 0, 10), decision.feedback());
        logAnswered(interview, current);

        NextAction action = overTokenBudget(interview) ? NextAction.END
                : resolveAction(decision.nextAction(), followUpAllowed, next.isPresent());
        switch (action) {
            case FOLLOW_UP -> interview.askFollowUp(followUpSpeaker, requireQuestion(decision), decision.whiteboard(),
                    decision.whiteboard() ? null : CodeEditor.language(decision.code()));
            case NEXT_QUESTION -> interview.ask(next.orElseThrow());
            case END -> finish(interview);
        }
        return initialised(interview);
    }

    /**
     * A system design answer: Claude scores it and runs the phase (told which phase the problem is in and how long
     * it has run), and {@link DesignFlow} keeps the phases in order, writing the transition itself when it has to
     * move the problem on.
     */
    private void answerDesign(Interview interview, InterviewTurn current, Interviewer followUpSpeaker,
            boolean followUpAllowed, Optional<InterviewQuestion> next) {
        DesignFlow.Status status = DesignFlow.status(interview, Instant.now());
        TurnDecision decision = ai.nextDesignTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(),
                new PhaseStatus(status.phase(), status.secondsInPhase()));
        current.recordEvaluation(clamp(decision.score(), 0, 10), decision.feedback());
        logAnswered(interview, current);
        DesignFlow.Step step = DesignFlow.resolve(decision, status, followUpAllowed, next.isPresent(),
                ThreadLocalRandom.current());
        if (overTokenBudget(interview)) {
            finish(interview);
            return;
        }
        if (step.phase() != status.phase()) {
            log.info("Interview {} design problem moves to {} after {}{}", interview.getId(), step.phase(),
                    seconds(status.secondsInPhase()), step.question() != null ? " (moved on by code)" : "");
        }
        switch (step.action()) {
            case FOLLOW_UP -> interview.askDesignFollowUp(followUpSpeaker,
                    step.question() != null ? step.question() : requireQuestion(decision), step.whiteboard(),
                    step.phase());
            case NEXT_QUESTION -> interview.ask(next.orElseThrow());
            case END -> finish(interview);
        }
    }

    /**
     * Revised code for a coding problem is run again on the inputs the interviewer checked earlier in the question
     * (like tests of their own), so a fix, or a regression, is shown to them without asking. Returns the inputs run.
     */
    private List<String> recheckOnSubmit(Interview interview, InterviewTurn current, TurnCode code) {
        InterviewQuestion question = current.getPlannedQuestion();
        if (code == null || question == null || question.getProblem() == null) {
            return List.of();
        }
        List<String> earlier = new ArrayList<>();
        for (InterviewTurn t : interview.getTurns()) {
            if (t != current && t.getPlannedQuestion() == question) {
                t.getCheckInputs().stream().filter(i -> !earlier.contains(i)).forEach(earlier::add);
            }
        }
        List<String> inputs = codeRunner.usableInputs(question.getProblem(), earlier);
        if (inputs.isEmpty()) {
            return List.of();
        }
        List<CaseResult> checks = codeRunner.check(question.getProblem(), code.getLanguage(), code.getSource(), inputs,
                inputs.size());
        current.recordCodeChecks(inputs, checks);
        return checks.isEmpty() ? List.of() : inputs;
    }

    /**
     * The turn holding the latest code for the question {@code current} belongs to, when the interviewer could run
     * it on inputs of their own: a coding problem with a signature, code in Java or Python, and a sandbox to run in.
     */
    private Optional<InterviewTurn> checkableCode(Interview interview, InterviewTurn current) {
        InterviewQuestion question = current.getPlannedQuestion();
        if (question == null || question.getProblem() == null || question.getProblem().signature() == null
                || codeRunner.cannotCheck() != null) {
            return Optional.empty();
        }
        InterviewTurn latest = null;
        for (InterviewTurn t : interview.getTurns()) {
            if (!t.isDropped() && t.hasCode() && t.getPlannedQuestion() == question) {
                latest = t;
            }
        }
        if (latest == null || (latest.getCode().getLanguage() != CodeLanguage.JAVA
                && latest.getCode().getLanguage() != CodeLanguage.PYTHON)) {
            return Optional.empty();
        }
        return Optional.of(latest);
    }

    /**
     * Code submitted for a coding problem is run against all its tests (hidden ones included) before Claude reads
     * it, so the interviewer knows whether it works. Nothing is recorded when it can't be run.
     */
    private void runTestsOnSubmit(InterviewTurn turn, TurnCode code) {
        InterviewQuestion question = turn.getPlannedQuestion();
        if (code == null || question == null || question.getProblem() == null) {
            return;
        }
        RunResult result = codeRunner.run(question.getProblem(), code.getLanguage(), code.getSource(), true);
        String summary = CodeRunner.summary(result);
        if (summary != null) {
            code.recordTests(result.ran() ? result.passed() : null, result.ran() ? result.total() : null, summary);
        }
    }

    /**
     * Runs the candidate's code against the visible tests (the examples) of a planned coding problem, for the
     * room's Run button. Nothing is stored and the interviewer doesn't see it.
     */
    @Transactional(readOnly = true)
    public RunResult runTests(Long id, Long questionId, CodeUpload upload) {
        Interview interview = find(id);
        InterviewQuestion question = interview.getPlan().stream().filter(q -> questionId.equals(q.getId())).findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        TurnCode code = code(upload);
        if (code == null) {
            throw new BadRequestException("Write some code to run.");
        }
        return codeRunner.run(question.getProblem(), code.getLanguage(), code.getSource(), false);
    }

    /** Starts a new attempt with the original's plan: the same main questions, in the same order. */
    public Interview reattempt(Long id) {
        Interview original = originalOf(find(id));
        if (!original.canBeReattempted()) {
            throw new BadRequestException(original.getStatus() == InterviewStatus.IN_PROGRESS
                    ? "Finish or end this interview before reattempting it."
                    : "This interview has no questions to replay.");
        }
        writeMissingProblems(original);
        Interview attempt = Interview.reattempt(original, interviews.maxAttempt(original) + 1);
        attempt.ask(attempt.getPlan().getFirst());
        Interview saved = interviews.save(attempt);
        log.info("Interview {} started: attempt {} of interview {} ({} questions)", saved.getId(),
                saved.getAttempt(), original.getId(), saved.getPlan().size());
        return initialised(saved);
    }

    /**
     * Gives a coding round planned before problems were structured (its questions only spoken text) a full problem
     * per question, on the original and every attempt, so the room shows it beside the editor and reattempts start
     * from the class and methods. One AI call; nothing changes when every problem already has one.
     */
    @Transactional
    public Interview addCodingProblems(Long id) {
        Interview original = originalOf(find(id));
        if (!original.isCodingRound()) {
            throw new BadRequestException("Only coding rounds have coding problems.");
        }
        writeMissingProblems(original);
        return initialised(original);
    }

    /**
     * See {@link #addCodingProblems}; attempts copy the plan's text, so their questions are matched by it. Problems
     * written before problems had tests get tests (one more AI call), checked against a reference solution.
     */
    private void writeMissingProblems(Interview original) {
        if (!original.isCodingRound()) {
            return;
        }
        List<Interview> family = new ArrayList<>();
        family.add(original);
        family.addAll(interviews.findByRetakeOfOrderByAttempt(original));
        List<InterviewQuestion> missing = original.getPlan().stream()
                .filter(q -> q.getCodeLanguage() != null && q.getProblem() == null).toList();
        if (!missing.isEmpty()) {
            List<CodingProblem> problems = ai.describeProblems(original, missing);
            for (int i = 0; i < missing.size(); i++) {
                attachEverywhere(family, missing.get(i).getText(), codeRunner.verify(problems.get(i)));
            }
            log.info("Interview {}: wrote {} coding problems for its plan ({} attempts)", original.getId(),
                    missing.size(), family.size());
        }
        List<InterviewQuestion> untested = original.getPlan().stream()
                .filter(q -> q.getProblem() != null && !q.getProblem().hasTests()).toList();
        if (!untested.isEmpty()) {
            List<ProblemTests> tests = ai.writeTests(original, untested);
            for (int i = 0; i < untested.size(); i++) {
                ProblemTests t = tests.get(i);
                CodingProblem problem = untested.get(i).getProblem();
                attachEverywhere(family, untested.get(i).getText(),
                        codeRunner.verify(problem.withTests(t.tests(), t.compare(), t.referenceSolution())));
            }
            log.info("Interview {}: wrote tests for {} coding problems ({} attempts)", original.getId(),
                    untested.size(), family.size());
        }
    }

    private static void attachEverywhere(List<Interview> family, String text, CodingProblem problem) {
        family.forEach(interview -> interview.getPlan().stream()
                .filter(q -> text.equals(q.getText()) || (q.getProblem() != null && problem.title() != null
                        && problem.title().equals(q.getProblem().title())))
                .forEach(q -> q.attachProblem(problem)));
    }

    /** The original interview and all its reattempts, in attempt order. */
    @Transactional(readOnly = true)
    public List<Interview> attempts(Long id) {
        Interview original = originalOf(find(id));
        List<Interview> all = new ArrayList<>();
        all.add(original);
        all.addAll(interviews.findByRetakeOfOrderByAttempt(original));
        return all;
    }

    /**
     * Candidate skips the waiting question (main or follow-up): it scores 0 and the next planned question is
     * asked. No AI call is needed.
     */
    public Interview skip(Long id, Integer responseSeconds) {
        return skip(id, null, responseSeconds);
    }

    /** As above; {@code turnId}, when given, is the turn being skipped, as for {@link #answer(Long, AnswerCommand)}. */
    public Interview skip(Long id, Long turnId, Integer responseSeconds) {
        Interview interview = lock(id);
        Optional<Interview> repeat = repeated(interview, turnId, InterviewTurn::isSkipped);
        if (repeat.isPresent()) {
            return repeat.get();
        }
        requireInProgress(interview);
        InterviewTurn current = interview.pendingTurn()
                .orElseThrow(() -> new BadRequestException("There is no question waiting for an answer."));
        current.recordSkip(responseSeconds);
        log.info("Interview {} question {} skipped after {}", interview.getId(), current.getSequence(),
                seconds(responseSeconds));
        interview.nextPlannedQuestion().ifPresentOrElse(interview::ask, () -> finishOrAbandon(interview));
        return initialised(interview);
    }

    /**
     * Initialises the lazy associations the DTOs read, while the session is still open. Every method that returns
     * an interview to the controller must go through this: paths that never call the AI (abandoning, skipping in a
     * reattempt) otherwise leave the company and panel as proxies and the response fails after the commit.
     */
    private static Interview initialised(Interview interview) {
        interview.getCompany().getName();
        interview.getInterviewers().size();
        interview.getFocusTopics().size();
        interview.getPlan().forEach(q -> q.getAskedBy().getName());
        interview.getTurns().forEach(t -> {
            t.getAskedBy().getName();
            Hibernate.initialize(t.getPlannedQuestion());
        });
        return interview;
    }

    /** The original interview, loaded (not a lazy proxy) so callers can use it after the transaction. */
    private static Interview originalOf(Interview interview) {
        return interview.isReattempt() ? (Interview) Hibernate.unproxy(interview.getRetakeOf()) : interview;
    }

    /**
     * "Ask AI" for a main question of an ended interview: a model answer and reading list, generated on first request
     * and stored on the planned question (each attempt has its own plan rows, so each attempt gets its own).
     */
    public StudyGuideNotes studyGuide(Long id, Long questionId) {
        Interview interview = requireEnded(id);
        InterviewQuestion question = interview.getPlan().stream()
                .filter(q -> q.getId().equals(questionId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        if (question.getStudyGuide() != null) {
            return question.getStudyGuide();
        }
        InterviewTurn main = interview.getTurns().stream()
                .filter(t -> !t.isFollowUp() && t.getPlannedQuestion() != null
                        && questionId.equals(t.getPlannedQuestion().getId()))
                .findFirst().orElse(null);
        String outcome = main == null || main.isDropped() ? "not reached"
                : main.isAnswered() ? "answered" : main.isSkipped() ? "skipped" : "not reached";

        long startedNanos = System.nanoTime();
        StudyGuideNotes notes = notes(ai.studyGuide(interview, question, outcome));
        question.recordStudyGuide(notes);
        log.info("Interview {} question {} study guide ({}) generated in {} ms", id, question.getPosition(), outcome,
                (System.nanoTime() - startedNanos) / 1_000_000);
        return notes;
    }

    /** "Ask AI" for an answered or skipped follow-up of an ended interview; stored on the follow-up turn. */
    public StudyGuideNotes followUpStudyGuide(Long id, Long turnId) {
        Interview interview = requireEnded(id);
        InterviewTurn followUp = interview.getTurns().stream()
                .filter(t -> t.getId().equals(turnId) && t.isFollowUp() && t.getPlannedQuestion() != null)
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Follow-up", turnId));
        if (followUp.getStudyGuide() != null) {
            return followUp.getStudyGuide();
        }
        if (!followUp.isResolved()) {
            throw new BadRequestException("This follow-up was never answered or skipped.");
        }
        InterviewQuestion question = followUp.getPlannedQuestion();
        int number = 1 + (int) interview.getTurns().stream()
                .filter(t -> t.isFollowUp() && t.getSequence() < followUp.getSequence()
                        && t.getPlannedQuestion() != null && question.getId().equals(t.getPlannedQuestion().getId()))
                .count();
        String outcome = followUp.isAnswered() ? "answered" : "skipped";

        long startedNanos = System.nanoTime();
        StudyGuideNotes notes = notes(ai.followUpStudyGuide(interview, followUp, number, outcome));
        followUp.recordStudyGuide(notes);
        log.info("Interview {} question {} follow-up {} study guide ({}) generated in {} ms", id,
                question.getPosition(), number, outcome, (System.nanoTime() - startedNanos) / 1_000_000);
        return notes;
    }

    private static StudyGuideNotes notes(StudyGuide guide) {
        List<StudyTopic> topics = guide.studyTopics() == null ? List.of() : guide.studyTopics();
        return new StudyGuideNotes(guide.modelAnswer(), topics.stream()
                .filter(t -> t.topic() != null && !t.topic().isBlank())
                .map(t -> new String[] {t.topic(), t.reason()})
                .toList());
    }

    /** Candidate ends the interview early. The unanswered question, if any, is dropped. */
    public Interview end(Long id) {
        Interview interview = lock(id);
        requireInProgress(interview);
        interview.dropPendingTurn();
        finishOrAbandon(interview);
        return initialised(interview);
    }

    /** Scores the interview, or abandons it if every question was skipped (nothing to evaluate). */
    private void finishOrAbandon(Interview interview) {
        if (interview.hasAnsweredTurns()) {
            finish(interview);
        } else {
            interview.abandon();
            log.info("Interview {} abandoned after {} with no answers, AI usage {}", interview.getId(),
                    seconds(interview.durationSeconds()), interview.getAiUsage());
            recordAttempts(interview);
        }
    }

    private static void logAnswered(Interview interview, InterviewTurn turn) {
        log.info("Interview {} question {}{} answered in {}, score {}/10", interview.getId(), turn.getSequence(),
                turn.isFollowUp() ? " (follow-up)" : "", seconds(turn.getResponseSeconds()), turn.getScore());
    }

    /** "1m 05s" style, or "unknown time" when the browser didn't send a timing. */
    static String seconds(Number value) {
        if (value == null) {
            return "unknown time";
        }
        long s = value.longValue();
        return s >= 60 ? String.format("%dm %02ds", s / 60, s % 60) : s + "s";
    }

    /**
     * Deletes the whole interview: the original and every reattempt, whichever attempt's id is given. Single
     * attempts can't be deleted on their own.
     */
    public void delete(Long id) {
        Interview original = originalOf(find(id));
        List<Interview> retakes = interviews.findByRetakeOfOrderByAttempt(original);
        List<Long> ids = new ArrayList<>(retakes.stream().map(Interview::getId).toList());
        ids.add(original.getId());
        problems.deleteAttempts(ids);
        designs.deleteAttempts(ids);
        interviews.deleteAll(retakes);
        interviews.delete(original);
    }

    private void finish(Interview interview) {
        FinalEvaluation eval = ai.finalEvaluation(interview);
        recordQuestionScores(interview, eval.questionScores());
        interview.complete(interview.scoreFromQuestions(), eval.summary(),
                nullToEmpty(eval.strengths()), nullToEmpty(eval.improvements()));
        if (interview.getRoundType() == RoundType.SYSTEM_DESIGN) {
            interview.recordDesignReview(designReview(eval));
        }
        recordAttempts(interview);
        log.info("Interview {} completed: score {}/100, {}/{} questions attempted, session {}, answering {}, "
                + "AI usage {}", interview.getId(), interview.getOverallScore(), interview.attemptedQuestions(),
                interview.getPlannedQuestions(), seconds(interview.durationSeconds()),
                seconds(interview.answeringSeconds()), interview.getAiUsage());
    }

    /** The phase scores (one per phase, the AI's first for each; -1 = not reached) and red flags, kept tidy. */
    static DesignReview designReview(FinalEvaluation eval) {
        Map<DesignPhase, PhaseScore> byPhase = new HashMap<>();
        for (PhaseScore p : nullToEmpty(eval.phaseScores())) {
            if (p != null && p.phase() != null) {
                byPhase.putIfAbsent(p.phase(), p);
            }
        }
        List<DesignReview.PhaseReview> phases = new ArrayList<>();
        for (DesignPhase phase : DesignPhase.values()) {
            PhaseScore p = byPhase.get(phase);
            if (p != null) {
                phases.add(new DesignReview.PhaseReview(phase, p.score() < 0 ? null : clamp(p.score(), 0, 10),
                        blankToNull(p.feedback())));
            }
        }
        List<String> flags = nullToEmpty(eval.redFlags()).stream().map(InterviewService::blankToNull)
                .filter(f -> f != null).toList();
        return new DesignReview(phases, flags);
    }

    /**
     * Stores each planned question's overall score. {@code scores} are by transcript number (the Nth main question
     * asked, as {@code InterviewPrompts.transcript} labels them); skipped questions score 0 without the AI, and an
     * answered question the AI left out gets the average of its turn scores.
     */
    private static void recordQuestionScores(Interview interview, List<QuestionScore> scores) {
        Map<Integer, QuestionScore> byNumber = new HashMap<>();
        for (QuestionScore s : nullToEmpty(scores)) {
            if (s != null) {
                byNumber.putIfAbsent(s.question(), s);
            }
        }
        int number = 0;
        for (InterviewTurn t : interview.getTurns()) {
            if (t.isDropped() || t.isFollowUp()) {
                continue;
            }
            number++;
            InterviewQuestion question = t.getPlannedQuestion();
            if (question == null) {
                continue;
            }
            if (t.isSkipped()) {
                question.recordOverall(0, null);
            } else if (t.isAnswered()) {
                QuestionScore s = byNumber.get(number);
                question.recordOverall(s == null ? averageTurnScore(interview, question) : clamp(s.score(), 0, 10),
                        s == null || s.feedback() == null || s.feedback().isBlank() ? null : s.feedback().strip());
            }
        }
    }

    /** The rounded average score of a question's resolved turns, follow-ups included (skips count as 0). */
    private static int averageTurnScore(Interview interview, InterviewQuestion question) {
        return (int) Math.round(interview.getTurns().stream()
                .filter(t -> t.getPlannedQuestion() == question && t.isResolved() && t.getScore() != null)
                .mapToInt(InterviewTurn::getScore).average().orElse(0));
    }

    /**
     * Normalises the requested focus topics into {@code errors}: catalog names where they match, blanks and
     * duplicates dropped, order kept (it is the priority order).
     */
    private List<String> focusTopics(List<String> requested, int questionCount, Map<String, String> errors) {
        if (requested == null) {
            return List.of();
        }
        List<String> topics = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : requested) {
            String t = blankToNull(raw);
            if (t == null) {
                continue;
            }
            if (t.length() > TopicCatalog.MAX_TOPIC_CHARS) {
                errors.put("topics", "Each topic must be " + TopicCatalog.MAX_TOPIC_CHARS + " characters or fewer.");
                return List.of();
            }
            String canonical = TopicCatalog.canonical(t);
            if (seen.add(TopicCatalog.key(canonical))) {
                topics.add(canonical);
            }
        }
        int max = TopicCatalog.maxTopics(questionCount);
        if (topics.size() > max) {
            errors.put("topics", "Choose at most " + max + " topics: each one needs at least one of the "
                    + questionCount + " main questions.");
        }
        return topics;
    }

    /**
     * The number of main questions (introduction excluded): {@code requested}, or the round type's default.
     * Out of range is reported in {@code errors} and the default returned, so the other checks can still run.
     */
    int questionCount(RoundType type, Integer requested, Map<String, String> errors) {
        RoundType.RoundFormat format = type.format();
        int fallback = format.defaultQuestions(props.maxQuestions());
        if (requested == null) {
            return fallback;
        }
        if (requested < format.minQuestions() || requested > format.maxQuestions()) {
            errors.put("questionCount", "A " + format.label() + " round has " + format.minQuestions() + " to "
                    + format.maxQuestions() + " " + format.units() + ".");
            return fallback;
        }
        return requested;
    }

    /**
     * The focus topic for each main question, in plan order: contiguous blocks in the order the topics were
     * given, with earlier topics taking the extra questions when they don't divide evenly (5 questions over
     * 3 topics is A, A, B, B, C). Empty when there are no focus topics.
     */
    static List<String> slotTopics(List<String> topics, int mainQuestions) {
        List<String> slots = new ArrayList<>();
        if (topics.isEmpty()) {
            return slots;
        }
        int n = Math.min(topics.size(), mainQuestions);
        for (int t = 0; t < n; t++) {
            int count = mainQuestions / n + (t < mainQuestions % n ? 1 : 0);
            for (int c = 0; c < count; c++) {
                slots.add(topics.get(t));
            }
        }
        return slots;
    }

    /**
     * Whether the interview's AI calls have used up {@code app.ai.max-tokens-per-interview}; then the answer just
     * scored is its last and the final evaluation follows. A backstop against a runaway discussion, not a budget.
     */
    private boolean overTokenBudget(Interview interview) {
        long cap = props.maxTokensPerInterview();
        long used = interview.getAiUsage().totalTokens();
        if (cap <= 0 || used < cap) {
            return false;
        }
        log.warn("Interview {} used {} AI tokens, over the cap of {}: ending it with the final evaluation",
                interview.getId(), used, cap);
        return true;
    }

    /** Claude must choose from the allowed actions; if it doesn't, fall back to the natural next step. */
    static NextAction resolveAction(NextAction requested, boolean followUpAllowed, boolean nextQuestionAllowed) {
        if (requested == NextAction.FOLLOW_UP && followUpAllowed) {
            return NextAction.FOLLOW_UP;
        }
        return nextQuestionAllowed ? NextAction.NEXT_QUESTION : NextAction.END;
    }

    private Interview find(Long id) {
        return interviews.findById(id).orElseThrow(() -> new NotFoundException("Interview", id));
    }

    /** Coaching is only for ended interviews, so it can't be used to look answers up mid-interview. */
    private Interview requireEnded(Long id) {
        Interview interview = find(id);
        if (interview.getStatus() == InterviewStatus.IN_PROGRESS) {
            throw new BadRequestException("Ask AI is available once the interview has ended.");
        }
        return interview;
    }

    private static void requireInProgress(Interview interview) {
        if (interview.getStatus() != InterviewStatus.IN_PROGRESS) {
            throw new BadRequestException("This interview has already ended.");
        }
    }

    /** The interview, row-locked until this transaction ends: for the requests that move it forward. */
    private Interview lock(Long id) {
        return interviews.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Interview", id));
    }

    /**
     * The stored text of an answer: what was said or typed, or a note that the drawing and/or code is the answer.
     * The same inputs always give the same text, which is how a repeated request is recognised.
     */
    private static String answerText(String said, TurnWhiteboard board, TurnCode code) {
        String text = said == null ? "" : said.strip();
        if (!text.isEmpty()) {
            return text;
        }
        if (board == null && code == null) {
            throw new BadRequestException("Type or say an answer, draw it on the whiteboard or write it in the code editor.");
        }
        return code == null ? WHITEBOARD_ONLY_ANSWER : board == null ? CODE_ONLY_ANSWER : BOARD_AND_CODE_ANSWER;
    }

    /**
     * Whether a request naming {@code turnId} was already applied. Empty when it should go ahead: no turn named, or
     * the named turn is the one waiting. The interview as it stands when the named turn was already resolved the way
     * this request would ({@code sameOutcome}): the request is a repeat. Otherwise the client is behind (the turn
     * was resolved differently, or isn't this interview's): a conflict, nothing changes.
     */
    private static Optional<Interview> repeated(Interview interview, Long turnId,
            java.util.function.Predicate<InterviewTurn> sameOutcome) {
        if (turnId == null) {
            return Optional.empty();
        }
        InterviewTurn turn = interview.getTurns().stream().filter(t -> turnId.equals(t.getId())).findFirst()
                .orElseThrow(() -> new ConflictException("That question isn't part of this interview."));
        if (interview.pendingTurn().filter(t -> t == turn).isPresent()) {
            return Optional.empty();
        }
        if (turn.isResolved() && sameOutcome.test(turn)) {
            log.info("Interview {} question {}: repeated request, already applied", interview.getId(),
                    turn.getSequence());
            return Optional.of(initialised(interview));
        }
        throw new ConflictException("That question has already been answered. Reload to see where the interview is.");
    }

    /** Validates the resume into {@code errors}; returns the normalised content type (null if invalid). */
    private static String checkResume(ResumeUpload resume, Map<String, String> errors) {
        if (resume == null || resume.data() == null || resume.data().length == 0) {
            errors.put("resume", "Upload your resume.");
            return null;
        }
        if (resume.data().length > MAX_RESUME_BYTES) {
            errors.put("resume", "Resume must be 10 MB or smaller.");
            return null;
        }
        String name = resume.fileName() == null ? "" : resume.fileName().toLowerCase();
        String type = resume.contentType() == null ? "" : resume.contentType().toLowerCase();
        if (type.equals("application/pdf") || name.endsWith(".pdf")) {
            if (!startsWith(resume.data(), "%PDF-")) {
                errors.put("resume", "That file isn't a valid PDF. Export your resume to PDF again, or upload text.");
                return null;
            }
            return "application/pdf";
        }
        if (type.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md")) {
            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(resume.data())).toString();
            } catch (CharacterCodingException e) {
                errors.put("resume", "That text file isn't readable (it must be UTF-8 text).");
                return null;
            }
            if (text.replaceAll("\\s", "").length() < MIN_RESUME_TEXT_CHARS) {
                errors.put("resume", "That resume looks empty. Upload the full resume.");
                return null;
            }
            return "text/plain";
        }
        errors.put("resume", "Resume must be a PDF or a plain-text (.txt/.md) file.");
        return null;
    }

    private static boolean startsWith(byte[] data, String prefix) {
        byte[] p = prefix.getBytes(StandardCharsets.ISO_8859_1);
        if (data.length < p.length) {
            return false;
        }
        for (int i = 0; i < p.length; i++) {
            if (data[i] != p[i]) {
                return false;
            }
        }
        return true;
    }

    /** Stored as the answer text when the candidate only drew. */
    static final String WHITEBOARD_ONLY_ANSWER = "(Answered on the whiteboard.)";

    /** Stored as the answer text when the candidate only wrote code. */
    static final String CODE_ONLY_ANSWER = "(Answered in the code editor.)";

    /** Stored as the answer text when the candidate drew and wrote code but said nothing. */
    static final String BOARD_AND_CODE_ANSWER = "(Answered on the whiteboard and in the code editor.)";

    private static TurnCode code(CodeUpload upload) {
        if (upload == null || upload.source() == null || upload.source().isBlank()) {
            return null;
        }
        if (upload.language() == null) {
            throw new BadRequestException("Choose the code's language.");
        }
        if (upload.source().length() > TurnCode.MAX_SOURCE_CHARS) {
            throw new BadRequestException("The code is too long (at most " + TurnCode.MAX_SOURCE_CHARS
                    + " characters).");
        }
        return new TurnCode(upload.language(), upload.source());
    }

    private static TurnWhiteboard whiteboard(WhiteboardUpload upload) {
        if (upload == null || upload.png() == null || upload.png().length == 0) {
            return null;
        }
        if (upload.png().length > TurnWhiteboard.MAX_PNG_BYTES) {
            throw new BadRequestException("The whiteboard image is too large. Simplify the drawing and try again.");
        }
        if (!startsWith(upload.png(), "\u0089PNG\r\n\u001a\n")) {
            throw new BadRequestException("The whiteboard image isn't a PNG.");
        }
        String scene = blankToNull(upload.scene());
        if (scene != null && scene.length() > TurnWhiteboard.MAX_SCENE_CHARS) {
            scene = null; // only used to reopen the board; the image is what counts
        }
        String outline = blankToNull(upload.outline());
        if (outline != null && outline.length() > TurnWhiteboard.MAX_OUTLINE_CHARS) {
            outline = outline.substring(0, TurnWhiteboard.MAX_OUTLINE_CHARS);
        }
        return new TurnWhiteboard(upload.png(), scene, outline);
    }

    /** A turn's whiteboard, for the report image and for reopening the board in the room. */
    @Transactional(readOnly = true)
    public TurnWhiteboard whiteboard(Long id, Long turnId) {
        InterviewTurn turn = find(id).getTurns().stream()
                .filter(t -> t.getId().equals(turnId) && t.hasWhiteboard())
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Whiteboard for turn", turnId));
        return (TurnWhiteboard) Hibernate.unproxy(turn.getWhiteboard());
    }

    private static String requireQuestion(TurnDecision decision) {
        String q = decision.nextQuestion();
        if (q == null || q.isBlank()) {
            throw new AiResponseException("The AI did not provide the follow-up question. Please resubmit your answer.");
        }
        return q.strip();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    /**
     * Interviews created before plans existed have turns but no plan: rebuild a plan from the main questions they
     * actually asked and link their turns to it, so question status and reattempts work for them too. Only touches
     * interviews whose plan is empty, so it is a no-op once everything has been backfilled.
     */
    @Transactional
    public void backfillLegacyPlans() {
        for (Interview interview : interviews.findAll()) {
            if (!interview.getPlan().isEmpty() || interview.getTurns().isEmpty()) {
                continue;
            }
            InterviewQuestion current = null;
            for (InterviewTurn turn : interview.getTurns()) {
                if (!turn.isFollowUp()) {
                    // No topic: legacy questions weren't labelled (and some predate the introduction question).
                    current = interview.plan(turn.getAskedBy(), null, turn.getQuestion());
                }
                turn.setPlannedQuestion(current);
            }
            log.info("Backfilled a {}-question plan for interview {}", interview.getPlan().size(), interview.getId());
        }
    }

    /**
     * Coding rounds planned before the problem catalog: links each problem whose title names a catalog problem,
     * gives the catalog its write-up if it has none (so its first pick costs no AI call), and records the ended
     * rounds' attempts, so earlier practice counts when problems are picked. Questions already linked are left
     * alone, so it is a no-op once done.
     */
    @Transactional
    public void backfillProblemAttempts() {
        int linked = 0;
        for (Interview interview : interviews.findAll()) {
            if (!interview.isCodingRound()) {
                continue;
            }
            boolean changed = false;
            for (InterviewQuestion q : interview.getPlan()) {
                if (q.getCatalogProblemId() != null || q.getProblem() == null) {
                    continue;
                }
                Optional<Long> id = problems.idForTitle(q.getProblem().title());
                if (id.isPresent()) {
                    q.linkCatalog(id.get());
                    problems.offerDefinition(id.get(), q.getProblem());
                    changed = true;
                    linked++;
                }
            }
            if (changed && interview.getStatus() != InterviewStatus.IN_PROGRESS) {
                recordAttempts(interview);
            }
        }
        if (linked > 0) {
            log.info("Linked {} earlier coding problems to the problem catalog", linked);
        }
    }
}
