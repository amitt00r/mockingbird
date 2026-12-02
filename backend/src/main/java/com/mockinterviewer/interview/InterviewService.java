package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.ProblemTests;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.StudyTopic;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.billing.BillingService;
import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeRunner;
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
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.topic.TopicCatalog;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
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
@Slf4j
@RequiredArgsConstructor
public class InterviewService
{

    public static final long MAX_RESUME_BYTES = 10L * 1024 * 1024;
    public static final int MIN_RESUME_TEXT_CHARS = 50;
    public static final int MAX_NAME_CHARS = 100;
    public static final int MAX_ROLE_CHARS = 150;
    public static final int MIN_JOB_DESCRIPTION_CHARS = 50;
    public static final int MAX_JOB_DESCRIPTION_CHARS = 20_000;
    public static final int MAX_ROUND_NAME_CHARS = 100;
    public static final int MAX_ROUND_DESCRIPTION_CHARS = 2_000;

    /** Stored as the answer text when the candidate only drew. */
    public static final String WHITEBOARD_ONLY_ANSWER = "(Answered on the whiteboard.)";

    /** Stored as the answer text when the candidate only wrote code. */
    public static final String CODE_ONLY_ANSWER = "(Answered in the code editor.)";

    /** Stored as the answer text when the candidate drew and wrote code but said nothing. */
    public static final String BOARD_AND_CODE_ANSWER = "(Answered on the whiteboard and in the code editor.)";

    private final InterviewRepository interviews;
    private final CompanyService companies;
    private final InterviewerService interviewers;
    private final InterviewerAssigner assigner;
    private final InterviewAi ai;
    private final AiProperties props;
    private final CodeRunner codeRunner;
    private final BillingService billing;
    private final ProblemService problems;
    private final StandardRoundPlanner standardPlanner;
    private final CodingRoundPlanner codingPlanner;
    private final DesignRoundPlanner designPlanner;
    private final DesignService designs;
    private final CodeEvaluation code;
    private final TurnFlow turns;
    private final InterviewCompletion completion;

    public record ResumeUpload(String fileName, String contentType, byte[] data)
    {
    }

    /** The round being practised; every part is optional. {@code topics} restricts the main questions. */
    public record RoundRequest(String name, String description, List<String> topics)
    {

        public static final RoundRequest NONE = new RoundRequest(null, null, List.of());
    }

    /**
     * How the interview is structured: the round type, how many main questions (introduction excluded; null = the
     * type's default, {@link RoundType.RoundFormat#defaultQuestions(int)}) and whether it opens with the candidate's introduction (null = no: interviews go straight into the
     * questions unless one is asked for). {@code problems} names catalog problems the candidate chose for a coding or
     * system design round ("URL shortener", "two-sum"); without any, the app picks them (on the focus topics, if any).
     */
    public record FormatRequest(RoundType type, Integer questions, Boolean introduction, List<String> problems)
    {

        public static final FormatRequest DEFAULT = new FormatRequest(null, null, null);

        public FormatRequest(RoundType type, Integer questions, Boolean introduction)
        {
            this(type, questions, introduction, List.of());
        }

        public FormatRequest
        {
            problems = problems == null ? List.of()
                    : problems.stream().filter(p -> p != null && !p.isBlank()).map(String::strip).toList();
        }
    }

    /**
     * Everything an interview is started with. {@code round} and {@code format} may be null (no round, the default
     * format); {@code answerPauseSeconds} is the hands-free pause (seconds of silence before an answer is submitted;
     * null = default).
     */
    public record StartCommand(String candidateName, String targetRole, String jobDescription, Long companyId,
            InterviewMode mode, RoundRequest round, FormatRequest format, ResumeUpload resume,
            Integer answerPauseSeconds)
    {

        public StartCommand
        {
            round = round == null ? RoundRequest.NONE : round;
            format = format == null ? FormatRequest.DEFAULT : format;
        }
    }

    /**
     * Checks every input (reporting all problems at once), has the AI choose the interviewers and who asks each
     * slot from the full context ({@link InterviewAi#assignPanel}, kept legal by {@link InterviewerAssigner}), then
     * plan the whole interview: the introduction (unless turned off) plus the main questions, each, when the round
     * has focus topics, on one of them ({@link #slotTopics}). The plan is stored before the first question is
     * asked.
     */
    public Interview start(StartCommand command)
    {
        String candidateName = command.candidateName();
        String targetRole = command.targetRole();
        String jobDescription = command.jobDescription();
        Long companyId = command.companyId();
        InterviewMode mode = command.mode();
        RoundRequest round = command.round();
        FormatRequest format = command.format();
        ResumeUpload resume = command.resume();
        Integer answerPauseSeconds = command.answerPauseSeconds();
        Map<String, String> errors = new LinkedHashMap<>();
        RoundType roundType = format.type() == null ? RoundType.STANDARD : format.type();
        boolean introduction = Boolean.TRUE.equals(format.introduction());
        int questionCount = questionCount(roundType, format.questions(), errors);
        List<String> requestedProblems = requestedProblems(roundType, format, round, errors);
        if (format.questions() == null && !requestedProblems.isEmpty())
        {
            // Chosen problems without a count: one main question each.
            questionCount = requestedProblems.size();
        }
        if (answerPauseSeconds != null && (answerPauseSeconds < Interview.MIN_ANSWER_PAUSE_SECONDS
                || answerPauseSeconds > Interview.MAX_ANSWER_PAUSE_SECONDS))
        {
            errors.put("answerPauseSeconds", "Choose a pause between " + Interview.MIN_ANSWER_PAUSE_SECONDS + " and "
                    + Interview.MAX_ANSWER_PAUSE_SECONDS + " seconds.");
        }
        String name = Values.blankToNull(candidateName);
        if (name == null)
        {
            errors.put("candidateName", "Enter your name.");
        }
        else if (name.length() > MAX_NAME_CHARS)
        {
            errors.put("candidateName", "Name must be " + MAX_NAME_CHARS + " characters or fewer.");
        }
        String role = Values.blankToNull(targetRole);
        if (role != null && role.length() > MAX_ROLE_CHARS)
        {
            errors.put("targetRole", "Target role must be " + MAX_ROLE_CHARS + " characters or fewer.");
        }
        String jd = Values.blankToNull(jobDescription);
        if (jd != null && jd.length() > MAX_JOB_DESCRIPTION_CHARS)
        {
            errors.put("jobDescription", "Job description must be " + MAX_JOB_DESCRIPTION_CHARS
                    + " characters or fewer.");
        }
        else if (jd != null && jd.length() < MIN_JOB_DESCRIPTION_CHARS)
        {
            errors.put("jobDescription", "That's too short to be a job description (at least "
                    + MIN_JOB_DESCRIPTION_CHARS + " characters). Paste the full posting or leave it empty.");
        }
        String roundName = Values.blankToNull(round.name());
        if (roundName != null && roundName.length() > MAX_ROUND_NAME_CHARS)
        {
            errors.put("roundName", "Round name must be " + MAX_ROUND_NAME_CHARS + " characters or fewer.");
        }
        String roundDescription = Values.blankToNull(round.description());
        if (roundDescription != null && roundDescription.length() > MAX_ROUND_DESCRIPTION_CHARS)
        {
            errors.put("roundDescription", "Round description must be " + MAX_ROUND_DESCRIPTION_CHARS
                    + " characters or fewer.");
        }
        List<String> topics = focusTopics(round.topics(), questionCount, errors);
        if (mode == null)
        {
            errors.put("mode", "Choose one-on-one or panel.");
        }
        Company company = companies.findById(companyId).orElse(null);
        if (companyId == null)
        {
            errors.put("companyId", "Choose a company.");
        }
        else if (company == null)
        {
            errors.put("companyId", "That company no longer exists. Choose another.");
        }
        else
        {
            long available = interviewers.countForCompany(companyId);
            if (available == 0)
            {
                errors.put("companyId", company.getName() + " has no interviewers yet. Add one on its company page.");
            }
            else if (mode == InterviewMode.PANEL && available < 2)
            {
                errors.put("companyId", company.getName() + " has only one interviewer, but a panel needs at "
                        + "least 2. Add another, or choose one-on-one.");
            }
        }
        String contentType = checkResume(resume, errors);
        if (!errors.isEmpty())
        {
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
        if (choice != null)
        {
            log.debug("Panel choice for {} at {}: {}", name, company.getName(), choice.reasoning());
        }
        InterviewerAssigner.Assignment assignment = assigner.resolve(choice, roster, mode, slotCount, introduction);
        List<Interviewer> panel = assignment.panel();
        interview.assignPanel(panel);
        List<PlanSlot> slots = new ArrayList<>();
        for (int i = 0; i < slotCount; i++)
        {
            boolean introSlot = introduction && i == 0;
            slots.add(new PlanSlot(assignment.askers().get(i),
                    introSlot || slotTopics.isEmpty() ? null : slotTopics.get(i - intro)));
        }
        plannerFor(roundType).plan(interview, slots, introduction, requestedProblems);
        interview.ask(interview.getPlan().getFirst());
        Interview saved = interviews.save(interview);
        billing.linkStartedInterview(saved);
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
            Map<String, String> errors)
    {
        if (format.problems().isEmpty())
        {
            return List.of();
        }
        int max = format.questions() == null ? type.format().maxQuestions()
                : Math.min(format.questions(), type.format().maxQuestions());
        if (type.format().planning() != RoundType.Planning.CATALOG)
        {
            errors.put("problems", "Only coding and system design rounds take problems from the catalog.");
            return List.of();
        }
        if (format.problems().size() > max)
        {
            errors.put("problems", max == 1 ? "A " + type.format().label() + " interview has one problem. Choose one."
                    : "Choose at most " + max + " problems for this round.");
            return List.of();
        }
        if (round != null && round.topics() != null && round.topics().stream().anyMatch(t -> t != null && !t.isBlank()))
        {
            errors.put("problems", "Choose problems or topics to pick them on, not both.");
            return List.of();
        }
        return switch (type)
        {
            case STANDARD -> List.of();
            case SYSTEM_DESIGN ->
            {
                DesignService.Resolution found = designs.resolve(format.problems());
                if (!found.unknown().isEmpty())
                {
                    DesignService.Unknown u = found.unknown().getFirst();
                    errors.put("problems", "There's no system design problem called \"" + u.name()
                            + "\" in the catalog." + (u.suggestions().isEmpty() ? ""
                                    : " Closest: " + String.join(", ", u.suggestions()) + "."));
                    yield List.of();
                }
                yield found.found().stream().map(DesignProblem::slug).toList();
            }
            case CODING ->
            {
                ProblemService.Resolution found = problems.resolve(format.problems());
                if (!found.unknown().isEmpty())
                {
                    errors.put("problems", "There's no coding problem called \"" + found.unknown().getFirst()
                            + "\" in the catalog.");
                    yield List.of();
                }
                yield found.slugs();
            }
        };
    }

    /** Who writes a round type's plan; a new type does not compile until it is given one here. */
    private RoundPlanner plannerFor(RoundType type)
    {
        return switch (type)
        {
            case STANDARD -> standardPlanner;
            case CODING -> codingPlanner;
            case SYSTEM_DESIGN -> designPlanner;
        };
    }

    /** Name and resume from the most recent interview: the defaults the assistant uses to start a new one. */
    public record LatestProfile(String candidateName, String targetRole, ResumeUpload resume)
    {
    }

    @Transactional(readOnly = true)
    public Optional<LatestProfile> latestProfile()
    {
        return interviews.findFirstByOrderByStartedAtDesc().map(i -> new LatestProfile(i.getCandidateName(),
                i.getTargetRole(), new ResumeUpload(i.getResumeFileName(), i.getResumeContentType(), i.getResumeData())));
    }

    /**
     * An interview with everything its report reads loaded: {@code id}'s, or the most recently started finished
     * (completed or abandoned) one when null, falling back to the most recent of any status.
     */
    @Transactional(readOnly = true)
    public Optional<Interview> reportOf(Long id)
    {
        Optional<Interview> found = id != null ? interviews.findById(id)
                : interviews.findFirstByStatusInOrderByStartedAtDesc(
                        List.of(InterviewStatus.COMPLETED, InterviewStatus.ABANDONED))
                        .or(interviews::findFirstByOrderByStartedAtDesc);
        return found.map(InterviewService::initialised);
    }

    /** A resume as used by one interview, for the assistant's resume tools. */
    public record UsedResume(Long interviewId, String candidateName, String targetRole, String company,
            java.time.Instant startedAt, ResumeUpload resume)
    {
    }

    /** The resume an interview used: {@code interviewId}'s, or the most recent interview's when null. */
    @Transactional(readOnly = true)
    public Optional<UsedResume> resumeOf(Long interviewId)
    {
        Optional<Interview> found = interviewId == null ? interviews.findFirstByOrderByStartedAtDesc()
                : interviews.findById(interviewId);
        return found.map(InterviewService::usedResume);
    }

    /** Every interview's resume, newest interview first (callers group identical files). */
    @Transactional(readOnly = true)
    public List<UsedResume> usedResumes()
    {
        return interviews.findAllByOrderByStartedAtDesc().stream().map(InterviewService::usedResume).toList();
    }

    private static UsedResume usedResume(Interview i)
    {
        return new UsedResume(i.getId(), i.getCandidateName(), i.getTargetRole(), i.getCompany().getName(),
                i.getStartedAt(), new ResumeUpload(i.getResumeFileName(), i.getResumeContentType(), i.getResumeData()));
    }

    @Transactional(readOnly = true)
    public Interview get(Long id)
    {
        return initialised(find(id));
    }

    @Transactional(readOnly = true)
    public List<Interview> list(List<InterviewStatus> statuses)
    {
        List<Interview> found = interviews.findByStatusIn(statuses);
        // The summaries count turns and the plan; load them while the session is open.
        found.forEach(i ->
        {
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
    /** The whiteboard as drawn when the answer was submitted: PNG bytes, Excalidraw scene JSON and a text outline. */
    public record WhiteboardUpload(byte[] png, String scene, String outline)
    {
    }

    /** The code editor's contents when the answer was submitted. */
    public record CodeUpload(CodeLanguage language, String source)
    {
    }

    /**
     * An answer. {@code turnId} is the waiting turn it answers, as the client saw it (null: whatever is waiting); it
     * makes the request safe to repeat (see {@link #answer(Long, AnswerCommand)}). With a {@code whiteboard} or
     * {@code code} the spoken or typed {@code text} may be empty.
     */
    public record AnswerCommand(Long turnId, String text, Integer responseSeconds, WhiteboardUpload whiteboard,
            CodeUpload code)
    {

        /** A spoken or typed answer to whatever is waiting. */
        public static AnswerCommand of(String text, Integer responseSeconds)
        {
            return new AnswerCommand(null, text, responseSeconds, null, null);
        }
    }

    /**
     * Records an answer and moves the interview on (scored by the AI: a follow-up, the next question or the end).
     * The interview is locked for the whole request, AI call included, so a second request for it fails rather than
     * being applied to what this one leaves. A request naming a turn that is already answered with the same text is
     * a repeat (a retried POST whose response was lost) and returns the interview as it stands.
     */
    public Interview answer(Long id, AnswerCommand command)
    {
        Interview interview = lock(id);
        TurnWhiteboard board = whiteboard(command.whiteboard());
        TurnCode submitted = code(command.code());
        String text = answerText(command.text(), board, submitted);
        Optional<Interview> repeat = repeated(interview, command.turnId(),
                t -> t.isAnswered() && text.equals(t.getAnswer()));
        if (repeat.isPresent())
        {
            return repeat.get();
        }
        requireInProgress(interview);
        InterviewTurn current = interview.pendingTurn()
                .orElseThrow(() -> new BadRequestException("There is no question waiting for an answer."));
        current.recordAnswer(text, command.responseSeconds(), board, submitted);
        code.runTestsOnSubmit(current, submitted);
        turns.advance(interview, current);
        return initialised(interview);
    }

    /**
     * Runs the candidate's code against the visible tests (the examples) of a planned coding problem, for the
     * room's Run button. Nothing is stored and the interviewer doesn't see it.
     */
    @Transactional(readOnly = true)
    public RunResult runTests(Long id, Long questionId, CodeUpload upload)
    {
        Interview interview = find(id);
        InterviewQuestion question = interview.getPlan().stream().filter(q -> questionId.equals(q.getId())).findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        TurnCode code = code(upload);
        if (code == null)
        {
            throw new BadRequestException("Write some code to run.");
        }
        return codeRunner.run(question.getProblem(), code.getLanguage(), code.getSource(), false);
    }

    /** Starts a new attempt with the original's plan: the same main questions, in the same order. */
    public Interview reattempt(Long id)
    {
        Interview original = originalOf(find(id));
        if (!original.canBeReattempted())
        {
            throw new BadRequestException(original.getStatus() == InterviewStatus.IN_PROGRESS
                    ? "Finish or end this interview before reattempting it."
                    : "This interview has no questions to replay.");
        }
        writeMissingProblems(original);
        Interview attempt = Interview.reattempt(original, interviews.maxAttempt(original) + 1);
        attempt.ask(attempt.getPlan().getFirst());
        Interview saved = interviews.save(attempt);
        billing.linkStartedInterview(saved);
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
    public Interview addCodingProblems(Long id)
    {
        Interview original = originalOf(find(id));
        if (!original.isCodingRound())
        {
            throw new BadRequestException("Only coding rounds have coding problems.");
        }
        writeMissingProblems(original);
        return initialised(original);
    }

    /**
     * See {@link #addCodingProblems}; attempts copy the plan's text, so their questions are matched by it. Problems
     * written before problems had tests get tests (one more AI call), checked against a reference solution.
     */
    private void writeMissingProblems(Interview original)
    {
        if (!original.isCodingRound())
        {
            return;
        }
        List<Interview> family = new ArrayList<>();
        family.add(original);
        family.addAll(interviews.findByRetakeOfOrderByAttempt(original));
        List<InterviewQuestion> missing = original.getPlan().stream()
                .filter(q -> q.getCodeLanguage() != null && q.getProblem() == null).toList();
        if (!missing.isEmpty())
        {
            List<CodingProblem> problems = ai.describeProblems(original, missing);
            for (int i = 0; i < missing.size(); i++)
            {
                attachEverywhere(family, missing.get(i).getText(), codeRunner.verify(problems.get(i)));
            }
            log.info("Interview {}: wrote {} coding problems for its plan ({} attempts)", original.getId(),
                    missing.size(), family.size());
        }
        List<InterviewQuestion> untested = original.getPlan().stream()
                .filter(q -> q.getProblem() != null && !q.getProblem().hasTests()).toList();
        if (!untested.isEmpty())
        {
            List<ProblemTests> tests = ai.writeTests(original, untested);
            for (int i = 0; i < untested.size(); i++)
            {
                ProblemTests t = tests.get(i);
                CodingProblem problem = untested.get(i).getProblem();
                attachEverywhere(family, untested.get(i).getText(),
                        codeRunner.verify(problem.withTests(t.tests(), t.compare(), t.referenceSolution())));
            }
            log.info("Interview {}: wrote tests for {} coding problems ({} attempts)", original.getId(),
                    untested.size(), family.size());
        }
    }

    private static void attachEverywhere(List<Interview> family, String text, CodingProblem problem)
    {
        family.forEach(interview -> interview.getPlan().stream()
                .filter(q -> text.equals(q.getText()) || (q.getProblem() != null && problem.title() != null
                        && problem.title().equals(q.getProblem().title())))
                .forEach(q -> q.attachProblem(problem)));
    }

    /** The original interview and all its reattempts, in attempt order. */
    @Transactional(readOnly = true)
    public List<Interview> attempts(Long id)
    {
        Interview original = originalOf(find(id));
        List<Interview> all = new ArrayList<>();
        all.add(original);
        all.addAll(interviews.findByRetakeOfOrderByAttempt(original));
        return all;
    }

    /**
     * Candidate skips the waiting question (main or follow-up): it scores 0 and the next planned question is
     * asked. No AI call is needed. {@code turnId}, when given, is the turn being skipped, as for
     * {@link #answer(Long, AnswerCommand)}.
     */
    public Interview skip(Long id, Long turnId, Integer responseSeconds)
    {
        Interview interview = lock(id);
        Optional<Interview> repeat = repeated(interview, turnId, InterviewTurn::isSkipped);
        if (repeat.isPresent())
        {
            return repeat.get();
        }
        requireInProgress(interview);
        InterviewTurn current = interview.pendingTurn()
                .orElseThrow(() -> new BadRequestException("There is no question waiting for an answer."));
        current.recordSkip(responseSeconds);
        log.info("Interview {} question {} skipped after {}", interview.getId(), current.getSequence(),
                Values.seconds(responseSeconds));
        interview.nextPlannedQuestion().ifPresentOrElse(interview::ask, () -> completion.finishOrAbandon(interview));
        return initialised(interview);
    }

    /**
     * Initialises the lazy associations the DTOs read, while the session is still open. Every method that returns
     * an interview to the controller must go through this: paths that never call the AI (abandoning, skipping in a
     * reattempt) otherwise leave the company and panel as proxies and the response fails after the commit.
     */
    private static Interview initialised(Interview interview)
    {
        interview.getCompany().getName();
        interview.getInterviewers().size();
        interview.getFocusTopics().size();
        interview.getPlan().forEach(q -> q.getAskedBy().getName());
        interview.getTurns().forEach(t ->
        {
            t.getAskedBy().getName();
            Hibernate.initialize(t.getPlannedQuestion());
        });
        return interview;
    }

    /** The original interview, loaded (not a lazy proxy) so callers can use it after the transaction. */
    private static Interview originalOf(Interview interview)
    {
        return interview.isReattempt() ? (Interview) Hibernate.unproxy(interview.getRetakeOf()) : interview;
    }

    /**
     * "Ask AI" for a main question of an ended interview: a model answer and reading list, generated on first request
     * and stored on the planned question (each attempt has its own plan rows, so each attempt gets its own).
     */
    public StudyGuideNotes studyGuide(Long id, Long questionId)
    {
        Interview interview = requireEnded(id);
        InterviewQuestion question = interview.getPlan().stream()
                .filter(q -> q.getId().equals(questionId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        if (question.getStudyGuide() != null)
        {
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
    public StudyGuideNotes followUpStudyGuide(Long id, Long turnId)
    {
        Interview interview = requireEnded(id);
        InterviewTurn followUp = interview.getTurns().stream()
                .filter(t -> t.getId().equals(turnId) && t.isFollowUp() && t.getPlannedQuestion() != null)
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Follow-up", turnId));
        if (followUp.getStudyGuide() != null)
        {
            return followUp.getStudyGuide();
        }
        if (!followUp.isResolved())
        {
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

    private static StudyGuideNotes notes(StudyGuide guide)
    {
        List<StudyTopic> topics = guide.studyTopics() == null ? List.of() : guide.studyTopics();
        return new StudyGuideNotes(guide.modelAnswer(), topics.stream()
                .filter(t -> t.topic() != null && !t.topic().isBlank())
                .map(t -> new String[] {t.topic(), t.reason()})
                .toList());
    }

    /** Candidate ends the interview early. The unanswered question, if any, is dropped. */
    public Interview end(Long id)
    {
        Interview interview = lock(id);
        requireInProgress(interview);
        interview.dropPendingTurn();
        completion.finishOrAbandon(interview);
        return initialised(interview);
    }

    /**
     * Deletes the whole interview: the original and every reattempt, whichever attempt's id is given. Single
     * attempts can't be deleted on their own.
     */
    public void delete(Long id)
    {
        Interview original = originalOf(find(id));
        List<Interview> retakes = interviews.findByRetakeOfOrderByAttempt(original);
        List<Long> ids = new ArrayList<>(retakes.stream().map(Interview::getId).toList());
        ids.add(original.getId());
        problems.deleteAttempts(ids);
        designs.deleteAttempts(ids);
        billing.interviewsDeleted(ids);
        interviews.deleteAll(retakes);
        interviews.delete(original);
    }

    /**
     * Normalises the requested focus topics into {@code errors}: catalog names where they match, blanks and
     * duplicates dropped, order kept (it is the priority order).
     */
    private List<String> focusTopics(List<String> requested, int questionCount, Map<String, String> errors)
    {
        if (requested == null)
        {
            return List.of();
        }
        List<String> topics = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : requested)
        {
            String t = Values.blankToNull(raw);
            if (t == null)
            {
                continue;
            }
            if (t.length() > TopicCatalog.MAX_TOPIC_CHARS)
            {
                errors.put("topics", "Each topic must be " + TopicCatalog.MAX_TOPIC_CHARS + " characters or fewer.");
                return List.of();
            }
            String canonical = TopicCatalog.canonical(t);
            if (seen.add(TopicCatalog.key(canonical)))
            {
                topics.add(canonical);
            }
        }
        int max = TopicCatalog.maxTopics(questionCount);
        if (topics.size() > max)
        {
            errors.put("topics", "Choose at most " + max + " topics: each one needs at least one of the "
                    + questionCount + " main questions.");
        }
        return topics;
    }

    /**
     * The number of main questions (introduction excluded): {@code requested}, or the round type's default.
     * Out of range is reported in {@code errors} and the default returned, so the other checks can still run.
     */
    int questionCount(RoundType type, Integer requested, Map<String, String> errors)
    {
        RoundType.RoundFormat format = type.format();
        int fallback = format.defaultQuestions(props.maxQuestions());
        if (requested == null)
        {
            return fallback;
        }
        if (requested < format.minQuestions() || requested > format.maxQuestions())
        {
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
    static List<String> slotTopics(List<String> topics, int mainQuestions)
    {
        List<String> slots = new ArrayList<>();
        if (topics.isEmpty())
        {
            return slots;
        }
        int n = Math.min(topics.size(), mainQuestions);
        for (int t = 0; t < n; t++)
        {
            int count = mainQuestions / n + (t < mainQuestions % n ? 1 : 0);
            for (int c = 0; c < count; c++)
            {
                slots.add(topics.get(t));
            }
        }
        return slots;
    }

    private Interview find(Long id)
    {
        return interviews.findById(id).orElseThrow(() -> new NotFoundException("Interview", id));
    }

    /** Coaching is only for ended interviews, so it can't be used to look answers up mid-interview. */
    private Interview requireEnded(Long id)
    {
        Interview interview = find(id);
        if (interview.getStatus() == InterviewStatus.IN_PROGRESS)
        {
            throw new BadRequestException("Ask AI is available once the interview has ended.");
        }
        return interview;
    }

    private static void requireInProgress(Interview interview)
    {
        if (interview.getStatus() != InterviewStatus.IN_PROGRESS)
        {
            throw new BadRequestException("This interview has already ended.");
        }
    }

    /** The interview, row-locked until this transaction ends: for the requests that move it forward. */
    private Interview lock(Long id)
    {
        return interviews.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Interview", id));
    }

    /**
     * The stored text of an answer: what was said or typed, or a note that the drawing and/or code is the answer.
     * The same inputs always give the same text, which is how a repeated request is recognised.
     */
    private static String answerText(String said, TurnWhiteboard board, TurnCode code)
    {
        String text = said == null ? "" : said.strip();
        if (!text.isEmpty())
        {
            return text;
        }
        if (board == null && code == null)
        {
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
            java.util.function.Predicate<InterviewTurn> sameOutcome)
    {
        if (turnId == null)
        {
            return Optional.empty();
        }
        InterviewTurn turn = interview.getTurns().stream().filter(t -> turnId.equals(t.getId())).findFirst()
                .orElseThrow(() -> new ConflictException("That question isn't part of this interview."));
        if (interview.pendingTurn().filter(t -> t == turn).isPresent())
        {
            return Optional.empty();
        }
        if (turn.isResolved() && sameOutcome.test(turn))
        {
            log.info("Interview {} question {}: repeated request, already applied", interview.getId(),
                    turn.getSequence());
            return Optional.of(initialised(interview));
        }
        throw new ConflictException("That question has already been answered. Reload to see where the interview is.");
    }

    /** Validates the resume into {@code errors}; returns the normalised content type (null if invalid). */
    private static String checkResume(ResumeUpload resume, Map<String, String> errors)
    {
        if (resume == null || resume.data() == null || resume.data().length == 0)
        {
            errors.put("resume", "Upload your resume.");
            return null;
        }
        if (resume.data().length > MAX_RESUME_BYTES)
        {
            errors.put("resume", "Resume must be 10 MB or smaller.");
            return null;
        }
        String name = resume.fileName() == null ? "" : resume.fileName().toLowerCase();
        String type = resume.contentType() == null ? "" : resume.contentType().toLowerCase();
        if (type.equals("application/pdf") || name.endsWith(".pdf"))
        {
            if (!startsWith(resume.data(), "%PDF-"))
            {
                errors.put("resume", "That file isn't a valid PDF. Export your resume to PDF again, or upload text.");
                return null;
            }
            return "application/pdf";
        }
        if (type.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md"))
        {
            String text;
            try
            {
                text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(resume.data())).toString();
            }
            catch (CharacterCodingException e)
            {
                errors.put("resume", "That text file isn't readable (it must be UTF-8 text).");
                return null;
            }
            if (text.replaceAll("\\s", "").length() < MIN_RESUME_TEXT_CHARS)
            {
                errors.put("resume", "That resume looks empty. Upload the full resume.");
                return null;
            }
            return "text/plain";
        }
        errors.put("resume", "Resume must be a PDF or a plain-text (.txt/.md) file.");
        return null;
    }

    private static boolean startsWith(byte[] data, String prefix)
    {
        byte[] p = prefix.getBytes(StandardCharsets.ISO_8859_1);
        if (data.length < p.length)
        {
            return false;
        }
        for (int i = 0; i < p.length; i++)
        {
            if (data[i] != p[i])
            {
                return false;
            }
        }
        return true;
    }

    private static TurnCode code(CodeUpload upload)
    {
        if (upload == null || upload.source() == null || upload.source().isBlank())
        {
            return null;
        }
        if (upload.language() == null)
        {
            throw new BadRequestException("Choose the code's language.");
        }
        if (upload.source().length() > TurnCode.MAX_SOURCE_CHARS)
        {
            throw new BadRequestException("The code is too long (at most " + TurnCode.MAX_SOURCE_CHARS
                    + " characters).");
        }
        return new TurnCode(upload.language(), upload.source());
    }

    private static TurnWhiteboard whiteboard(WhiteboardUpload upload)
    {
        if (upload == null || upload.png() == null || upload.png().length == 0)
        {
            return null;
        }
        if (upload.png().length > TurnWhiteboard.MAX_PNG_BYTES)
        {
            throw new BadRequestException("The whiteboard image is too large. Simplify the drawing and try again.");
        }
        if (!startsWith(upload.png(), "\u0089PNG\r\n\u001a\n"))
        {
            throw new BadRequestException("The whiteboard image isn't a PNG.");
        }
        String scene = Values.blankToNull(upload.scene());
        if (scene != null && scene.length() > TurnWhiteboard.MAX_SCENE_CHARS)
        {
            scene = null; // only used to reopen the board; the image is what counts
        }
        String outline = Values.blankToNull(upload.outline());
        if (outline != null && outline.length() > TurnWhiteboard.MAX_OUTLINE_CHARS)
        {
            outline = outline.substring(0, TurnWhiteboard.MAX_OUTLINE_CHARS);
        }
        return new TurnWhiteboard(upload.png(), scene, outline);
    }

    /** A turn's whiteboard, for the report image and for reopening the board in the room. */
    @Transactional(readOnly = true)
    public TurnWhiteboard whiteboard(Long id, Long turnId)
    {
        InterviewTurn turn = find(id).getTurns().stream()
                .filter(t -> t.getId().equals(turnId) && t.hasWhiteboard())
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Whiteboard for turn", turnId));
        return (TurnWhiteboard) Hibernate.unproxy(turn.getWhiteboard());
    }

    /**
     * Interviews created before plans existed have turns but no plan: rebuild a plan from the main questions they
     * actually asked and link their turns to it, so question status and reattempts work for them too. Only touches
     * interviews whose plan is empty, so it is a no-op once everything has been backfilled.
     */
    @Transactional
    public void backfillLegacyPlans()
    {
        for (Interview interview : interviews.findAll())
        {
            if (!interview.getPlan().isEmpty() || interview.getTurns().isEmpty())
            {
                continue;
            }
            InterviewQuestion current = null;
            for (InterviewTurn turn : interview.getTurns())
            {
                if (!turn.isFollowUp())
                {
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
    public void backfillProblemAttempts()
    {
        int linked = 0;
        for (Interview interview : interviews.findAll())
        {
            if (!interview.isCodingRound())
            {
                continue;
            }
            boolean changed = false;
            for (InterviewQuestion q : interview.getPlan())
            {
                if (q.getCatalogProblemId() != null || q.getProblem() == null)
                {
                    continue;
                }
                Optional<Long> id = problems.idForTitle(q.getProblem().title());
                if (id.isPresent())
                {
                    q.linkCatalog(id.get());
                    problems.offerDefinition(id.get(), q.getProblem());
                    changed = true;
                    linked++;
                }
            }
            if (changed && interview.getStatus() != InterviewStatus.IN_PROGRESS)
            {
                completion.recordAttempts(interview);
            }
        }
        if (linked > 0)
        {
            log.info("Linked {} earlier coding problems to the problem catalog", linked);
        }
    }
}
