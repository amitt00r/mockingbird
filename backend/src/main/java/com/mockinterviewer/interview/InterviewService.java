package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.ProblemTests;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.StudyTopic;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.billing.BillingService;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateService;
import com.mockinterviewer.candidate.ResumeUpload;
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
import com.mockinterviewer.interview.InterviewDtos.InterviewDetail;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.topic.TopicCatalog;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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
    private final CandidateService candidates;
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
     * Everything an interview is started with. {@code candidateId} is who takes it (their name and resume text are
     * used). {@code round} and {@code format} may be null (no round, the default format); {@code answerPauseSeconds}
     * is the hands-free pause (seconds of silence before an answer is submitted; null = default).
     */
    public record StartCommand(Long candidateId, String targetRole, String jobDescription, Long companyId,
            InterviewMode mode, RoundRequest round, FormatRequest format, Integer answerPauseSeconds)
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
        String targetRole = command.targetRole();
        String jobDescription = command.jobDescription();
        Long companyId = command.companyId();
        InterviewMode mode = command.mode();
        RoundRequest round = command.round();
        FormatRequest format = command.format();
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
        Candidate candidate = candidates.find(command.candidateId()).orElse(null);
        if (candidate == null)
        {
            errors.put("candidateId", command.candidateId() == null ? "Choose who is taking the interview."
                    : "That candidate no longer exists. Choose another.");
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
        List<String> topics = focusTopics(roundType, round.topics(), questionCount, errors);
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
        if (!errors.isEmpty())
        {
            throw new ValidationException(errors);
        }

        Interview interview = new Interview(candidate, role, jd, company, mode);
        interview.defineRound(roundName, roundDescription, topics);
        interview.setAnswerPauseSeconds(answerPauseSeconds);
        interview.defineFormat(roundType, questionCount, introduction);
        // Slot 1 is the introduction, if asked for; with focus topics, each main question covers one of them.
        List<String> slotTopics = slotTopics(topics, questionCount);
        int intro = introduction ? 1 : 0;
        int slotCount = questionCount + intro;

        // The AI picks the panel and who asks each slot from the full context; the assigner keeps it legal.
        List<Interviewer> roster = interviewers.forCompany(companyId);
        // Every round type and roster size: the AI also says whether anyone there can run this round at all.
        PanelAssignment choice = ai.assignPanel(interview, roster, assigner.panelSize(mode, roster.size()), slotTopics);
        if (choice != null)
        {
            log.debug("Panel choice for candidate {} at {}: {}", candidate.getId(), company.getName(),
                    choice.reasoning());
            if (!choice.suited())
            {
                String needed = Values.blankToNull(choice.missingExpertise());
                throw new ValidationException(Map.of("companyId", "Nobody at " + company.getName()
                        + " is suited to run a " + roundType.format().label().toLowerCase(Locale.ROOT) + " round"
                        + (needed == null ? "" : " (" + needed + " is needed)")
                        + ". Add one on its company page, or choose another company."));
            }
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

    /**
     * An interview with everything its report reads loaded: {@code id}'s, or the most recently started finished
     * (completed or abandoned) one when null, falling back to the most recent of any status; those defaults are
     * {@code candidateId}'s when given, else anyone's.
     */
    @Transactional(readOnly = true)
    public Optional<Interview> reportOf(Long id, Long candidateId)
    {
        List<InterviewStatus> finished = List.of(InterviewStatus.COMPLETED, InterviewStatus.ABANDONED);
        Optional<Interview> found = id != null ? interviews.findById(id)
                : candidateId != null
                        ? interviews.findFirstByCandidate_IdAndStatusInOrderByStartedAtDesc(candidateId, finished)
                                .or(() -> interviews.findFirstByCandidate_IdOrderByStartedAtDesc(candidateId))
                        : interviews.findFirstByStatusInOrderByStartedAtDesc(finished)
                                .or(interviews::findFirstByOrderByStartedAtDesc);
        return found.map(InterviewService::initialised);
    }

    @Transactional(readOnly = true)
    public Interview get(Long id)
    {
        return initialised(find(id));
    }

    /**
     * The interview as its report shows it; its scores by topic use the same topics as the dashboard
     * ({@link QuestionTopics}), which for coding questions needs the catalog problems' main concepts.
     */
    public InterviewDetail detail(Interview interview)
    {
        Set<Long> problemIds = interview.mainPlan().stream()
                .map(InterviewQuestion::getCatalogProblemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Concept> mainConcepts = problemIds.isEmpty() ? Map.of() : problems.mainConcepts(problemIds);
        return InterviewDetail.from(interview, q -> QuestionTopics.categories(interview, q, mainConcepts),
                scoreAcrossAttempts(interview));
    }

    /** The overall score of this interview with its reattempts ({@link Interview#scoreAcrossAttempts}); null for one attempt. */
    private Integer scoreAcrossAttempts(Interview interview)
    {
        if (interview.getId() == null)
        {
            return null;
        }
        Interview original = interview.isReattempt() ? interviews.findById(interview.getRetakeOf().getId()).orElseThrow()
                : interviews.findById(interview.getId()).orElseThrow();
        List<Interview> all = new ArrayList<>();
        all.add(original);
        all.addAll(interviews.findByRetakeOfOrderByAttempt(original));
        return all.size() < 2 ? null : Interview.scoreAcrossAttempts(all);
    }

    /**
     * The overall score across attempts for each listed interview that has completed reattempts, keyed by the
     * original's id, from the listed rows (list completed interviews to get every completed attempt).
     */
    public Map<Long, Integer> scoresAcrossAttempts(List<Interview> listed)
    {
        Map<Long, List<Interview>> byOriginal = listed.stream().collect(Collectors.groupingBy(
                i -> i.isReattempt() ? i.getRetakeOf().getId() : i.getId()));
        Map<Long, Integer> scores = new HashMap<>();
        byOriginal.forEach((id, attempts) ->
        {
            Integer score = Interview.scoreAcrossAttempts(attempts);
            if (score != null)
            {
                scores.put(id, score);
            }
        });
        return scores;
    }

    /**
     * Reattempts completed while a reattempt's total took each question's best score over the earlier attempts get
     * their own total back (each attempt is scored on its own; {@link Interview#scoreAcrossAttempts} combines them).
     * A no-op once every total is its own.
     */
    public void rescoreReattempts()
    {
        long fixed = interviews.findAll().stream().filter(Interview::isReattempt)
                .filter(Interview::rescoreFromQuestions).count();
        if (fixed > 0)
        {
            log.info("Rescored {} reattempt(s) from their own question scores", fixed);
        }
    }

    /** Interviews with these statuses, newest first: one candidate's, or everyone's when {@code candidateId} is null. */
    @Transactional(readOnly = true)
    public List<Interview> list(List<InterviewStatus> statuses, Long candidateId)
    {
        List<Interview> found = candidateId == null ? interviews.findByStatusIn(statuses)
                : interviews.findByStatusInAndCandidate(statuses, candidateId);
        // The summaries count turns and the plan; load them while the session is open.
        found.forEach(i ->
        {
            Hibernate.initialize(i.getCandidate());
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
        if (board != null && command.text() != null && text.equals(command.text().strip())
                && showsNothingNew(interview, current, board))
        {
            board = null;
        }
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
        Hibernate.initialize(interview.getCandidate());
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
        deleteWithAttempts(originalOf(find(id)));
    }

    private void deleteWithAttempts(Interview original)
    {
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
     * Deletes a candidate with all their transactional data: every interview (originals and reattempts) and its
     * problem and design attempts. Companies, interviewers and the catalogs stay. Token usage records stay too, marked
     * as belonging to deleted interviews, as when an interview is deleted.
     */
    public void deleteCandidate(Long candidateId)
    {
        Candidate candidate = candidates.get(candidateId);
        List<Interview> theirs = interviews.findByCandidateOrderByStartedAtDesc(candidate);
        deleteFamilies(theirs);
        log.info("Candidate {}: deleted {} interview(s)", candidateId, theirs.size());
        candidates.delete(candidate);
    }

    /** Deletes each of these interviews' originals with all their reattempts, once each. */
    private void deleteFamilies(List<Interview> some)
    {
        Map<Long, Interview> originals = new LinkedHashMap<>();
        some.forEach(i ->
        {
            Interview original = originalOf(i);
            originals.putIfAbsent(original.getId(), original);
        });
        originals.values().forEach(this::deleteWithAttempts);
    }

    /** How many interviews (attempts counted separately) each candidate has, by candidate id. */
    @Transactional(readOnly = true)
    public Map<Long, Long> interviewCounts()
    {
        Map<Long, Long> counts = new LinkedHashMap<>();
        interviews.countByCandidate().forEach(row -> counts.put((Long) row[0], (Long) row[1]));
        return counts;
    }

    /**
     * Interviews from before candidates have only a typed name and their own resume: makes a candidate for each name
     * (case and spacing ignored), most recently used first, up to {@link CandidateService#MAX_CANDIDATES} in all,
     * from the newest interview's name and resume (text read locally, no AI call), and links their interviews and
     * attempts. Interviews under names beyond the limit are deleted, as deleting a candidate would. A no-op once every
     * interview has a candidate.
     */
    public void backfillCandidates()
    {
        List<Interview> unlinked = interviews.findByCandidateIsNullOrderByStartedAtDesc();
        if (unlinked.isEmpty())
        {
            return;
        }
        Map<String, Candidate> byName = new LinkedHashMap<>();
        candidates.list().forEach(c -> byName.put(nameKey(c.getName()), c));
        Map<String, List<Interview>> groups = new LinkedHashMap<>();
        unlinked.forEach(i -> groups.computeIfAbsent(nameKey(i.getCandidateName()), k -> new ArrayList<>()).add(i));
        for (Map.Entry<String, List<Interview>> group : groups.entrySet())
        {
            Candidate candidate = byName.get(group.getKey());
            if (candidate == null && byName.size() < CandidateService.MAX_CANDIDATES)
            {
                Interview newest = group.getValue().getFirst();
                candidate = candidates.adopt(newest.getCandidateName().strip(), new ResumeUpload(
                        newest.getResumeFileName(), newest.getResumeContentType(), newest.getResumeData()));
                byName.put(group.getKey(), candidate);
                log.info("Candidate {} ({}) made from {} earlier interview(s)", candidate.getId(),
                        candidate.getName(), group.getValue().size());
            }
            if (candidate == null)
            {
                log.warn("Deleting {} interview(s) by \"{}\": at most {} candidates can be enrolled",
                        group.getValue().size(), group.getValue().getFirst().getCandidateName(),
                        CandidateService.MAX_CANDIDATES);
                deleteFamilies(group.getValue());
                continue;
            }
            Candidate owner = candidate;
            group.getValue().forEach(i -> i.belongTo(owner));
            List<Long> ids = group.getValue().stream().map(Interview::getId).toList();
            problems.assignCandidate(owner.getId(), ids);
            designs.assignCandidate(owner.getId(), ids);
        }
    }

    private static String nameKey(String name)
    {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Normalises the requested focus topics into {@code errors}: catalog names where they match, blanks and
     * duplicates dropped, order kept (it is the priority order). A coding round also drops topics that narrow
     * nothing ("Data Structures & Algorithms": every coding problem is one), which would only repeat "any problem"
     * as their own row in the report.
     */
    private List<String> focusTopics(RoundType roundType, List<String> requested, int questionCount,
            Map<String, String> errors)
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
            if (roundType == RoundType.CODING && Concept.forTopic(canonical).isEmpty())
            {
                continue;
            }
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
     * Whether {@code board} shows the same as the last board sent for {@code current}'s question: the same outline
     * (components, labels, connections and counts of unlabelled shapes and strokes), so only moved or restyled. The
     * room holds such a board back already; this catches older pages. Each board sent is another image for the AI,
     * and turn calls keep every one, so a repeat costs tokens on every later turn while saying nothing new. Only
     * dropped when the answer has words of its own, since a drawing alone is the whole answer.
     */
    private static boolean showsNothingNew(Interview interview, InterviewTurn current, TurnWhiteboard board)
    {
        if (board.getOutline() == null || board.getOutline().isBlank() || current.getPlannedQuestion() == null)
        {
            return false;
        }
        return interview.getTurns().stream()
                .filter(t -> t.getPlannedQuestion() == current.getPlannedQuestion() && t.hasWhiteboard())
                .reduce((first, second) -> second)
                .map(t -> board.getOutline().strip().equals(
                        t.getWhiteboard().getOutline() == null ? null : t.getWhiteboard().getOutline().strip()))
                .orElse(false);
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
