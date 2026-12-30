package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodeEditor;
import com.mockinterviewer.ai.AiOutputs.CodeMethod;
import com.mockinterviewer.ai.AiOutputs.CodeParameter;
import com.mockinterviewer.ai.AiOutputs.CodeSignature;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.CompareMode;
import com.mockinterviewer.ai.AiOutputs.Diagram;
import com.mockinterviewer.ai.AiOutputs.DiagramKind;
import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.AiOutputs.ProblemExample;
import com.mockinterviewer.ai.AiOutputs.ProblemLanguage;
import com.mockinterviewer.ai.AiOutputs.ProblemTest;
import com.mockinterviewer.ai.AiOutputs.QuestionScore;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.StudyTopic;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.ai.AiOutputs.ValueType;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.common.BadRequestException;
import com.mockinterviewer.common.ConflictException;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.candidate.ResumeUpload;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.interview.InterviewService.AnswerCommand;
import com.mockinterviewer.interview.InterviewService.FormatRequest;
import com.mockinterviewer.interview.InterviewService.RoundRequest;
import com.mockinterviewer.interview.InterviewService.StartCommand;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerRepository;
import com.mockinterviewer.problem.AttemptStatus;
import com.mockinterviewer.problem.ProblemAttempt;
import com.mockinterviewer.problem.ProblemAttemptRepository;
import com.mockinterviewer.problem.ProblemDefinitionRepository;
import com.mockinterviewer.problem.ProblemService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import com.mockinterviewer.progress.ProgressDtos;
import com.mockinterviewer.progress.ProgressDtos.RoundProgress;
import com.mockinterviewer.progress.ProgressDtos.TopicProgress;
import com.mockinterviewer.progress.ProgressService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


/** End-to-end interview state machine against an in-memory DB, with Claude mocked out. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;DB_CLOSE_DELAY=-1",
        "app.ai.max-questions=2",
        "app.ai.max-follow-ups=1"
})
@AutoConfigureMockMvc
@RequiredArgsConstructor
class InterviewFlowTest
{

    private static final List<String> PLAN = List.of("Tell me about yourself.", "Design a cache?", "Lead a migration?");
    private static final String MAX_DEPTH = """
            class Solution {
                public int maxDepth(TreeNode root) {
                    return root == null ? 0 : 1 + Math.max(maxDepth(root.left), maxDepth(root.right));
                }
            }
            """;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    private final InterviewService service;
    private final InterviewRepository interviews;
    private final CompanyRepository companies;
    private final InterviewerRepository interviewers;
    private final MockMvc mvc;
    private final ProblemService problems;
    private final ProblemAttemptRepository problemAttempts;
    private final ProblemDefinitionRepository problemDefinitions;
    private final ProgressService progress;
    private final CandidateRepository candidates;

    private Company company;
    private Candidate alex;

    @MockitoBean InterviewAi ai;

    @BeforeEach
    void setUp()
    {
        interviews.deleteAll();
        candidates.deleteAll();
        problemAttempts.deleteAll();
        problemDefinitions.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        company = companies.save(new Company("Acme " + System.nanoTime(), "Tech", "", "System design", null));
        alex = candidate("Alex");
        interviewers.save(new Interviewer("Priya", "Staff Engineer", 12, "Java", "", null, company));
        interviewers.save(new Interviewer("Sam", "EM", 9, "Leadership", "", null, company));
        // max-questions=2, so the plan is the introduction plus 2 main questions.
        when(ai.planInterview(any(), any())).thenReturn(List.of(
                new PlannedQuestion("Hello", PLAN.get(0)),
                new PlannedQuestion("Caching", PLAN.get(1)),
                new PlannedQuestion("Leadership", PLAN.get(2))));
        when(ai.writeCatalogProblems(any())).thenAnswer(inv -> writeUps(inv.getArgument(0)));
        when(ai.finalEvaluation(any())).thenReturn(
                new FinalEvaluation(List.of(new QuestionScore(1, 4, "Thin intro."),
                        new QuestionScore(2, 14, " Strong overall. ")), "Solid.", List.of("Clear"), List.of("Depth")));
    }

    @Test
    void startPlansEveryQuestionUpFrontAndAsksTheFirst() throws Exception
    {
        Interview started = start(InterviewMode.PANEL);

        assertThat(started.getPlan()).extracting(InterviewQuestion::getText).containsExactlyElementsOf(PLAN);
        assertThat(started.getPlan().getFirst().getTopic()).isEqualTo("Introduction");
        Long first = started.getPlan().get(0).getAskedBy().getId();
        assertThat(started.getPlan().get(1).getAskedBy().getId()).as("rotates through the panel").isNotEqualTo(first);
        assertThat(started.getPlan().get(2).getAskedBy().getId()).isEqualTo(first);
        assertThat(started.getPlannedQuestions()).isEqualTo(3);
        assertThat(started.getTurns()).singleElement().extracting(InterviewTurn::getQuestion).isEqualTo(PLAN.get(0));

        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(jsonPath("$.questions.length()").value(3))
                .andExpect(jsonPath("$.questions[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.questions[1].status").value("NOT_ATTEMPTED"));
    }

    @Test
    void startReportsEveryInvalidFieldAtOnceWithoutPlanning() throws Exception
    {
        mvc.perform(multipart("/api/interviews")
                        .param("jobDescription", "Too short.")
                        .param("mode", "PANEL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.candidateId").value(containsString("Choose")))
                .andExpect(jsonPath("$.errors.jobDescription").exists())
                .andExpect(jsonPath("$.errors.companyId").exists());
        mvc.perform(multipart("/api/interviews")
                        .param("candidateId", "999999")
                        .param("companyId", String.valueOf(company.getId()))
                        .param("mode", "ONE_ON_ONE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.candidateId").value(containsString("no longer exists")));

        Company solo = companies.save(new Company("Solo " + System.nanoTime(), "", "", "", null));
        interviewers.save(new Interviewer("Lee", "Engineer", 5, "", "", null, solo));
        mvc.perform(multipart("/api/interviews")
                        .param("candidateId", String.valueOf(alex.getId()))
                        .param("companyId", String.valueOf(solo.getId()))
                        .param("mode", "PANEL"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.companyId").value(containsString("panel")));

        verify(ai, never()).planInterview(any(), any());
    }

    @Test
    void followUpsHangOffTheirQuestionAndMainQuestionsComeFromThePlan() throws Exception
    {
        Long id = start(InterviewMode.PANEL).getId();

        // A follow-up on the introduction, asked by whoever asked it.
        decide(NextAction.FOLLOW_UP, 6, "Why Java?");
        Interview i = service.answer(id, AnswerCommand.of("I build APIs.", 30));
        InterviewTurn followUp = i.getTurns().getLast();
        assertThat(followUp.isFollowUp()).isTrue();
        assertThat(followUp.getPlannedQuestion().getPosition()).isEqualTo(1);
        assertThat(followUp.getAskedBy().getId()).isEqualTo(i.getPlan().getFirst().getAskedBy().getId());
        assertThat(i.getTurns().getFirst().getResponseSeconds()).isEqualTo(30);

        // A second follow-up exceeds max-follow-ups, so the next planned question is asked as written.
        decide(NextAction.FOLLOW_UP, 7, "And why not Go?");
        i = service.answer(id, AnswerCommand.of("Mature ecosystem.", 30));
        assertThat(i.getTurns().getLast().getQuestion()).isEqualTo(PLAN.get(1));
        assertThat(i.getTurns().getLast().getPlannedQuestion().getPosition()).isEqualTo(2);

        decide(NextAction.NEXT_QUESTION, 8, "");
        i = service.answer(id, AnswerCommand.of("LRU with a TTL.", 30));
        assertThat(i.getTurns().getLast().getQuestion()).isEqualTo(PLAN.get(2));

        // Plan exhausted: NEXT_QUESTION is coerced to END and the interview is scored.
        decide(NextAction.NEXT_QUESTION, 9, "");
        i = service.answer(id, AnswerCommand.of("I led one.", 30));
        assertThat(i.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        // The total averages the main questions' overall scores (the introduction's 4 is left out): question 2's
        // 14 is clamped to 10 and question 3, which the AI left out, gets its turn score of 9.
        assertThat(i.getOverallScore()).isEqualTo(95);
        assertThat(i.attemptedQuestions()).as("the follow-up doesn't count as a question").isEqualTo(3);

        // Through HTTP: per-question results, and the panel must not double counts in list summaries.
        mvc.perform(get("/api/interviews/" + id))
                .andExpect(jsonPath("$.questions[0].status").value("ANSWERED"))
                .andExpect(jsonPath("$.questions[0].score").value(6))
                .andExpect(jsonPath("$.questions[0].followUps.length()").value(1))
                .andExpect(jsonPath("$.questions[0].overallScore").value(4))
                .andExpect(jsonPath("$.questions[1].overallScore").value(10))
                .andExpect(jsonPath("$.questions[1].overallFeedback").value("Strong overall."))
                .andExpect(jsonPath("$.questions[2].overallScore").value(9))
                .andExpect(jsonPath("$.questions[2].status").value("ANSWERED"));
        mvc.perform(get("/api/interviews?status=COMPLETED"))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].attemptedQuestions").value(3))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].plannedQuestions").value(3));
    }

    @Test
    void skippingMovesToTheNextPlannedQuestionWithoutAnyAiCall()
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();

        Interview i = service.skip(id, null, 5);
        InterviewTurn skipped = i.getTurns().getFirst();
        assertThat(skipped.isSkipped()).isTrue();
        assertThat(skipped.getScore()).isZero();
        assertThat(skipped.getResponseSeconds()).isEqualTo(5);
        assertThat(i.getTurns().getLast().getQuestion()).isEqualTo(PLAN.get(1));

        service.skip(id, null, 5);
        Interview ended = service.skip(id, null, 5);
        // Everything skipped: nothing to evaluate, so it is abandoned rather than scored.
        assertThat(ended.getStatus()).isEqualTo(InterviewStatus.ABANDONED);
        assertThat(ended.skippedQuestions()).isEqualTo(3);
        verify(ai, never()).nextTurn(any(), any(), anyBoolean(), anyBoolean());
        verify(ai, never()).finalEvaluation(any());
    }

    @Test
    void endingEarlyLeavesTheRestNotAttemptedAndReattemptsReplayThePlan() throws Exception
    {
        Long originalId = start(InterviewMode.PANEL).getId();
        decide(NextAction.NEXT_QUESTION, 4, "");
        service.answer(originalId, AnswerCommand.of("Hi, I'm Alex.", 30));
        Interview original = service.end(originalId);
        assertThat(original.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        // Only the introduction was answered: it is scored, but unreached main questions count 0 in the total.
        assertThat(original.getPlan()).extracting(InterviewQuestion::getOverallScore).containsExactly(4, null, null);
        assertThat(original.getOverallScore()).isZero();
        mvc.perform(get("/api/interviews/" + originalId))
                .andExpect(jsonPath("$.questions[0].status").value("ANSWERED"))
                .andExpect(jsonPath("$.questions[1].status").value("NOT_ATTEMPTED"))
                .andExpect(jsonPath("$.questions[2].status").value("NOT_ATTEMPTED"));

        Interview retake = service.reattempt(originalId);
        assertThat(retake.getAttempt()).isEqualTo(2);
        assertThat(retake.getRetakeOf().getId()).isEqualTo(originalId);
        // The same main questions, by the same people; the introduction is not asked again.
        assertThat(retake.hasIntroduction()).isFalse();
        assertThat(retake.getPlan()).extracting(InterviewQuestion::getText).containsExactlyElementsOf(PLAN.subList(1, 3));
        assertThat(retake.getPlan()).extracting(q -> q.getAskedBy().getId())
                .containsExactlyElementsOf(original.getPlan().stream().skip(1).map(q -> q.getAskedBy().getId()).toList());
        assertThat(retake.getTurns()).singleElement().extracting(InterviewTurn::getQuestion).isEqualTo(PLAN.get(1));
        assertThat(retake.mainQuestions()).isEqualTo(2);
        assertThat(retake.getPlan()).as("scores are not copied").allMatch(q -> q.getOverallScore() == null);

        // Reattempting a reattempt copies the same plan again, as attempt 3.
        Interview third = service.reattempt(retake.getId());
        assertThat(third.getAttempt()).isEqualTo(3);
        assertThat(third.getPlan()).extracting(InterviewQuestion::getText).containsExactlyElementsOf(PLAN.subList(1, 3));
        assertThat(service.attempts(third.getId())).extracting(Interview::getAttempt).containsExactly(1, 2, 3);

        // Deleting goes by interview, not attempt: deleting via a reattempt removes everything.
        service.delete(retake.getId());
        assertThat(interviews.findAll()).isEmpty();
    }

    @Test
    void eachAttemptScoresOnItsOwnAndTheOverallScoreTakesEachQuestionsBest() throws Exception
    {
        // Original: introduction 5 (not in the total), first main question 9, second 2 → 55.
        Long originalId = start(InterviewMode.PANEL).getId();
        decide(NextAction.NEXT_QUESTION, 5, "");
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(List.of(new QuestionScore(1, 5, ""),
                new QuestionScore(2, 9, ""), new QuestionScore(3, 2, "")), "Mixed.", List.of(), List.of()));
        service.answer(originalId, AnswerCommand.of("Hi, I'm Alex.", 30));
        service.answer(originalId, AnswerCommand.of("An LRU cache with a hash map.", 30));
        Interview original = service.answer(originalId, AnswerCommand.of("Not sure.", 30));
        assertThat(original.getOverallScore()).isEqualTo(55);

        // Second attempt: the first question skipped, the second now 4: its own total is (0 + 4) / 2 → 20.
        Interview second = service.reattempt(originalId);
        service.skip(second.getId(), second.getTurns().getFirst().getId(), 5);
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(List.of(new QuestionScore(2, 4, "")),
                "Better.", List.of(), List.of()));
        second = service.answer(second.getId(), AnswerCommand.of("Plan it in phases.", 30));
        assertThat(second.getPlan()).extracting(InterviewQuestion::getOverallScore).containsExactly(0, 4);
        assertThat(second.getOverallScore()).isEqualTo(20);
        // Over both attempts each question counts at its best: (9 + 4) / 2 → 65.
        assertThat(service.detail(second).scoreAcrossAttempts()).isEqualTo(65);
        assertThat(service.detail(original).scoreAcrossAttempts()).isEqualTo(65);

        // A total stored the old way (best of the earlier attempts) is given back its own score on startup.
        Interview stored = interviews.findById(second.getId()).orElseThrow();
        org.springframework.test.util.ReflectionTestUtils.setField(stored, "overallScore", 65);
        interviews.save(stored);
        service.rescoreReattempts();
        assertThat(interviews.findById(second.getId()).orElseThrow().getOverallScore()).isEqualTo(20);
        assertThat(interviews.findById(originalId).orElseThrow().getOverallScore()).isEqualTo(55);

        // Third attempt: the first question again, worse (3), then ended: (3 + 0) / 2 → 15, the overall stays 65.
        Interview third = service.reattempt(originalId);
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(List.of(new QuestionScore(1, 3, "")),
                "Rusty.", List.of(), List.of()));
        service.answer(third.getId(), AnswerCommand.of("A cache.", 30));
        Interview ended = service.end(third.getId());
        assertThat(ended.getOverallScore()).isEqualTo(15);
        assertThat(service.detail(ended).scoreAcrossAttempts()).isEqualTo(65);
        assertThat(service.scoresAcrossAttempts(service.list(List.of(InterviewStatus.COMPLETED), null)))
                .containsExactly(java.util.Map.entry(originalId, 65));
        assertThat(interviews.findById(originalId).orElseThrow().getOverallScore()).as("earlier totals stay")
                .isEqualTo(55);

        // The progress dashboard counts the three attempts as one interview at its best: the best total (65) and
        // each main question's best score (9 from the original, 4 from the second attempt), so no skip is left.
        RoundProgress standard = progress.dashboard(alex.getId()).rounds().stream()
                .filter(r -> r.roundType() == RoundType.STANDARD).findFirst().orElseThrow();
        assertThat(standard.interviews()).isEqualTo(1);
        assertThat(standard.averageScore()).isEqualTo(65);
        assertThat(standard.questions()).isEqualTo(2);
        assertThat(standard.topics().stream().mapToInt(TopicProgress::questions).sum()).isEqualTo(2);
        assertThat(standard.topics()).extracting(TopicProgress::skipped).containsOnly(0);
    }

    @Test
    void studyGuidesAreGeneratedOnceAfterTheInterviewAndStoredPerQuestion() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        Long firstId = service.get(id).getPlan().get(0).getId();
        Long secondId = service.get(id).getPlan().get(1).getId();
        mvc.perform(post("/api/interviews/" + id + "/questions/" + firstId + "/study-guide"))
                .andExpect(status().isBadRequest());

        decide(NextAction.FOLLOW_UP, 4, "Why backend?");
        service.answer(id, AnswerCommand.of("Hi, I'm Alex.", 30));
        decide(NextAction.NEXT_QUESTION, 5, "");
        service.answer(id, AnswerCommand.of("I like APIs.", 20));
        Interview ended = service.end(id);
        Long followUpId = ended.getTurns().stream().filter(InterviewTurn::isFollowUp).findFirst().orElseThrow().getId();
        Long secondMainId = ended.getTurns().stream().filter(t -> !t.isFollowUp()).toList().get(1).getId();
        when(ai.studyGuide(any(), any(), any())).thenReturn(new StudyGuide("I'm Alex, a backend engineer.",
                List.of(new StudyTopic("Elevator\tpitch", "Too short."), new StudyTopic(" ", "dropped"))));
        when(ai.followUpStudyGuide(any(), any(), eq(1), eq("answered"))).thenReturn(
                new StudyGuide("Because I enjoy designing APIs.", List.of(new StudyTopic("API design", "Be specific."))));

        mvc.perform(post("/api/interviews/" + id + "/questions/" + firstId + "/study-guide"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelAnswer").value("I'm Alex, a backend engineer."))
                .andExpect(jsonPath("$.studyTopics.length()").value(1))
                .andExpect(jsonPath("$.studyTopics[0].topic").value("Elevator pitch"))
                .andExpect(jsonPath("$.studyTopics[0].reason").value("Too short."));
        verify(ai).studyGuide(any(), any(), eq("answered"));
        mvc.perform(post("/api/interviews/" + id + "/turns/" + followUpId + "/study-guide"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelAnswer").value("Because I enjoy designing APIs."));

        // Stored: asking again doesn't call Claude, and the report includes both.
        mvc.perform(post("/api/interviews/" + id + "/questions/" + firstId + "/study-guide")).andExpect(status().isOk());
        mvc.perform(post("/api/interviews/" + id + "/turns/" + followUpId + "/study-guide")).andExpect(status().isOk());
        verify(ai, times(1)).studyGuide(any(), any(), any());
        verify(ai, times(1)).followUpStudyGuide(any(), any(), anyInt(), any());
        mvc.perform(get("/api/interviews/" + id))
                .andExpect(jsonPath("$.questions[0].studyGuide.modelAnswer").value("I'm Alex, a backend engineer."))
                .andExpect(jsonPath("$.questions[0].followUps[0].studyGuide.studyTopics[0].topic").value("API design"))
                .andExpect(jsonPath("$.questions[1].studyGuide").doesNotExist());

        // The second main question was dropped when the interview ended: coached as not reached.
        mvc.perform(post("/api/interviews/" + id + "/questions/" + secondId + "/study-guide")).andExpect(status().isOk());
        verify(ai).studyGuide(any(), any(), eq("not reached"));
        // Main turns go through the question endpoint, not the follow-up one.
        mvc.perform(post("/api/interviews/" + id + "/turns/" + secondMainId + "/study-guide"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/interviews/" + id + "/questions/999999/study-guide")).andExpect(status().isNotFound());
    }

    @Test
    void answerPauseIsSavedCopiedToReattemptsAndValidated() throws Exception
    {
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, null, 5));
        mvc.perform(get("/api/interviews/" + started.getId())).andExpect(jsonPath("$.answerPauseSeconds").value(5));
        service.end(started.getId());
        assertThat(service.reattempt(started.getId()).getAnswerPauseSeconds()).isEqualTo(5);

        assertThat(start(InterviewMode.ONE_ON_ONE).getAnswerPauseSeconds()).as("default").isEqualTo(10);

        assertThatThrownBy(() -> service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, null, 2)))
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("answerPauseSeconds"));
    }

    @Test
    void skippingTheIntroductionPlansOnlyMainQuestionsAndReattemptsKeepIt() throws Exception
    {
        when(ai.planInterview(any(), any())).thenReturn(List.of(
                new PlannedQuestion("Caching", "Design a cache?"),
                new PlannedQuestion("Queues", "Kafka vs SQS?"),
                new PlannedQuestion("Leadership", "Lead a migration?")));
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(null, 3, false),
                null));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PlanSlot>> slots = ArgumentCaptor.forClass(List.class);
        verify(ai).planInterview(any(), slots.capture());
        assertThat(slots.getValue()).hasSize(3);
        assertThat(started.hasIntroduction()).isFalse();
        assertThat(started.getPlan()).extracting(InterviewQuestion::getTopic)
                .containsExactly("Caching", "Queues", "Leadership");
        assertThat(started.getPlannedQuestions()).isEqualTo(3);
        assertThat(started.getTurns()).singleElement().extracting(InterviewTurn::getQuestion).isEqualTo("Design a cache?");
        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(jsonPath("$.introduction").value(false))
                .andExpect(jsonPath("$.roundType").value("STANDARD"));

        service.end(started.getId());
        assertThat(service.reattempt(started.getId()).hasIntroduction()).isFalse();
    }

    @Test
    void standardQuestionsKeepCatalogCategoriesWithTheFocusTopicFirstAndReattemptsCopyThem()
    {
        when(ai.planInterview(any(), any())).thenReturn(List.of(
                new PlannedQuestion("Hello", "Tell me about yourself.", false, CodeEditor.NONE, List.of("Behavioural (STAR)")),
                // Claude left the slot's topic out and added a name that isn't in the catalog.
                new PlannedQuestion("Consumer lag", "How do you handle consumer lag?", false, CodeEditor.NONE,
                        List.of("Delivery Guarantees & Idempotency", "Made-up Topic", "k8s", "Redis")),
                new PlannedQuestion("Billing", "Walk me through our billing flow.", false, CodeEditor.NONE,
                        List.of("API Design"))));
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                new RoundRequest(null, null, List.of("Kafka", "Our Billing Platform")), new FormatRequest(null, 2, true),
                null));

        assertThat(started.getPlan()).extracting(InterviewQuestion::getCategories).containsExactly(
                List.of(),
                List.of("Apache Kafka", "Delivery Guarantees & Idempotency", "Kubernetes"),
                List.of("Our Billing Platform", "API Design"));

        service.end(started.getId());
        assertThat(service.reattempt(started.getId()).getPlan()).extracting(InterviewQuestion::getCategories)
                .as("the introduction is not asked again")
                .containsExactly(List.of("Apache Kafka", "Delivery Guarantees & Idempotency", "Kubernetes"),
                        List.of("Our Billing Platform", "API Design"));
    }

    @Test
    void questionCountIsChosenPerInterviewAndValidated()
    {
        when(ai.planInterview(any(), any())).thenAnswer(inv ->
        {
            List<PlanSlot> s = inv.getArgument(1);
            return s.stream().map(slot -> new PlannedQuestion("T", "Q?")).toList();
        });
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.STANDARD, 4, null), null));
        assertThat(started.getPlan()).as("no introduction unless asked for").hasSize(4);
        assertThat(started.hasIntroduction()).isFalse();
        assertThat(started.mainQuestions()).isEqualTo(4);

        assertThatThrownBy(() -> service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(null, Interview.MAX_QUESTIONS + 1, null), null)))
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("questionCount"));
        assertThatThrownBy(() -> service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                new RoundRequest(null, null, List.of("Kafka", "Redis", "Java Core")),
                new FormatRequest(null, 2, null), null)))
                .as("more topics than questions")
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("topics"));
    }

    @Test
    void aCodingRoundHasTwoProblemsByDefaultEachInTheCodeEditor() throws Exception
    {
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, null, true), null));

        // Picked from the catalog in code: no planning call, but the panel is still chosen by the AI.
        verify(ai, never()).planInterview(any(), any());
        verify(ai).assignPanel(any(), any(), anyInt(), any());
        verify(ai).writeCatalogProblems(org.mockito.ArgumentMatchers.argThat(r -> r.size() == 2));
        assertThat(started.isCodingRound()).isTrue();
        assertThat(started.mainQuestions()).isEqualTo(Interview.DEFAULT_CODING_PROBLEMS);
        // Medium first, preferring the problem tagged for this company; then another concept.
        assertThat(started.getPlan().get(1).getProblem().title()).isEqualTo("Alpha Trees");
        assertThat(started.getPlan().get(2).getProblem().title()).isIn("Beta Graphs", "Gamma Heaps");
        assertThat(started.getPlan()).extracting(InterviewQuestion::getCodeLanguage)
                .containsExactly(null, CodeLanguage.JAVA, CodeLanguage.JAVA);
        assertThat(started.getPlan()).extracting(InterviewQuestion::isWhiteboard).containsOnly(false);
        assertThat(started.getPlan().get(1).getTopic()).isEqualTo("Trees");
        assertThat(started.getPlan().get(1).getCatalogProblemId()).isNotNull();
        // What is said comes from templates around each problem's neutral spoken prompt.
        String opening = started.getPlan().getFirst().getText();
        assertThat(opening).startsWith("Hi Alex, I'm ");
        assertThat(CodingScript.INTRODUCTIONS).anyMatch(opening::endsWith);
        assertThat(started.getPlan().get(1).getText())
                .isEqualTo("Thanks for that. Let's move on to the coding problem. Spoken Alpha Trees.");
        assertThat(started.getPlan().get(2).getText()).startsWith("Let's move on to the next problem. Spoken ");
        assertThat(started.getPlan().getFirst().getProblem()).isNull();
        assertThat(started.getPlan().get(2).getProblem().signature().methods().getFirst().returnType())
                .isEqualTo(ValueType.INT);
        assertThat(started.maxFollowUps(1)).as("the AI decides; only a runaway limit applies")
                .isEqualTo(Interview.CODING_FOLLOW_UP_LIMIT);

        // Stored as JSON and read back, on the detail DTO and in a reattempt.
        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].problem").doesNotExist())
                .andExpect(jsonPath("$.questions[1].problem.title").value("Alpha Trees"))
                .andExpect(jsonPath("$.questions[1].problem.examples[0].diagram.kind").value("BINARY_TREE"))
                .andExpect(jsonPath("$.questions[1].problem.signature.methods[0].parameters[0].type").value("TREE_NODE"));
        service.end(started.getId());
        // Ended before any problem was reached: recorded, but they don't count as seen.
        assertThat(problems.attemptsOf(alex.getId())).extracting(ProblemAttempt::getStatus)
                .containsOnly(AttemptStatus.NOT_REACHED).hasSize(2);
        Interview retake = service.reattempt(started.getId());
        assertThat(retake.getPlan()).extracting(InterviewQuestion::getText)
                .containsExactly("Spoken Alpha Trees.", started.getPlan().get(2).getProblem().spokenPrompt());
        assertThat(retake.getPlan()).extracting(InterviewQuestion::getCatalogProblemId)
                .containsExactly(started.getPlan().get(1).getCatalogProblemId(),
                        started.getPlan().get(2).getCatalogProblemId());
        assertThat(retake.getPlan().getFirst().getProblem().statement()).isEqualTo("Given `root`, return its depth.");

        // Written once: the next round reuses the stored write-ups.
        Interview again = service.start(new StartCommand(
                alex.getId(), "Python Developer", null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, 1, null), null));
        assertThat(again.getPlan().getFirst().getProblem().title()).isEqualTo("Alpha Trees");
        assertThat(again.getPlan().getFirst().getText()).startsWith("Hi Alex, I'm ").endsWith("Spoken Alpha Trees.");
        assertThat(again.getPlan().getFirst().getCodeLanguage()).as("the role names Python").isEqualTo(CodeLanguage.PYTHON);
        verify(ai, times(1)).writeCatalogProblems(any());

        assertThatThrownBy(() -> service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, Interview.MAX_CODING_PROBLEMS + 1, null),
                null)))
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("questionCount"));
    }

    @Test
    void olderCodingRoundsGetTheirProblemsWrittenOnceForTheOriginalAndEveryAttempt()
    {
        Long id = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE, RoundRequest.NONE,
                new FormatRequest(RoundType.CODING, null, true), null)).getId();
        service.end(id);
        // As if planned before problems were structured: the questions are only the text that was read out.
        Interview legacy = service.get(id);
        legacy.getPlan().forEach(q -> q.attachProblem(null));
        interviews.save(legacy);
        assertThat(service.get(id).getPlan()).extracting(InterviewQuestion::getProblem).containsOnlyNulls();

        when(ai.describeProblems(any(), any())).thenReturn(List.of(
                problem("Hashing", "Hi Alex, let's start with a pair-sum problem.", ProblemLanguage.JAVA),
                problem("Trees", "Next, a tree problem.", ProblemLanguage.JAVA)));
        Interview retake = service.reattempt(id);

        verify(ai).describeProblems(any(), org.mockito.ArgumentMatchers.argThat(qs -> qs.size() == 2));
        // The original keeps what was read out, now with its problems; the retake asks only the spoken prompts.
        assertThat(service.get(id).getPlan()).extracting(InterviewQuestion::getProblem).containsExactly(null,
                service.get(id).getPlan().get(1).getProblem(), service.get(id).getPlan().get(2).getProblem());
        assertThat(service.get(id).getPlan().get(1).getText()).startsWith("Thanks for that.");
        assertThat(retake.getPlan()).extracting(InterviewQuestion::getText)
                .containsExactly("Hi Alex, let's start with a pair-sum problem.", "Next, a tree problem.");
        assertThat(retake.getPlan()).extracting(InterviewQuestion::getProblem).doesNotContainNull();

        // Already written: no second call.
        service.addCodingProblems(id);
        verify(ai).describeProblems(any(), any());
        assertThatThrownBy(() -> service.addCodingProblems(start(InterviewMode.ONE_ON_ONE).getId()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void aCandidateIsNotAskedACodingProblemTheySolvedWellOrSawThisWeek()
    {
        FormatRequest oneProblem = new FormatRequest(RoundType.CODING, 1, null);

        // Alex scores 6/10 on the company's tagged medium problem: solved well.
        Interview first = playOneProblem(alex.getId(), 6);
        assertThat(first.getPlan().getFirst().getProblem().title()).isEqualTo("Alpha Trees");
        assertThat(problems.attemptsOf(alex.getId())).singleElement().satisfies(a ->
        {
            assertThat(a.getProblem().getSlug()).isEqualTo("alpha-trees");
            assertThat(a.getStatus()).isEqualTo(AttemptStatus.ANSWERED);
            assertThat(a.getScore()).isEqualTo(6);
            assertThat(a.solvedWell()).isTrue();
            assertThat(a.getResponseSeconds()).isEqualTo(60);
            assertThat(a.getFollowUps()).isZero();
            assertThat(a.getInterviewId()).isEqualTo(first.getId());
        });

        // So the next round gets the other medium problem, and answering it poorly still keeps it out for a week.
        Interview second = playOneProblem(alex.getId(), 3);
        assertThat(second.getPlan().getFirst().getProblem().title()).isEqualTo("Beta Graphs");

        // With no medium problem left, the difficulty widens rather than repeating one.
        Interview third = service.start(new StartCommand(alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, oneProblem, null));
        assertThat(third.getPlan().getFirst().getProblem().title()).isIn("Gamma Heaps", "Delta Arrays");
        verify(ai, times(3)).writeCatalogProblems(any());

        // Another candidate gets the tagged problem, from its stored write-up: no AI call.
        Interview sams = service.start(new StartCommand(sam().getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, oneProblem, null));
        assertThat(sams.getPlan().getFirst().getProblem().title()).isEqualTo("Alpha Trees");
        verify(ai, times(3)).writeCatalogProblems(any());

        // Deleting an interview deletes its attempts.
        service.delete(first.getId());
        assertThat(problems.attemptsOf(alex.getId())).extracting(a -> a.getProblem().getSlug()).containsExactly("beta-graphs");
    }

    @Test
    void codingRoundsFromBeforeTheCatalogAreLinkedToItByTitleAndCountAsPractice()
    {
        Interview done = playOneProblem(alex.getId(), 8);
        // As if played before the catalog existed: no link, no attempts, no stored write-up.
        Interview legacy = service.get(done.getId());
        legacy.getPlan().forEach(q -> q.linkCatalog(null));
        interviews.save(legacy);
        problemAttempts.deleteAll();
        problemDefinitions.deleteAll();

        service.backfillProblemAttempts();

        assertThat(service.get(done.getId()).getPlan().getFirst().getCatalogProblemId()).isNotNull();
        assertThat(problems.attemptsOf(alex.getId())).singleElement()
                .satisfies(a -> assertThat(a.getScore()).isEqualTo(8));
        assertThat(problemDefinitions.count()).as("its write-up is offered to the catalog").isEqualTo(1);
        service.backfillProblemAttempts();
        assertThat(problems.attemptsOf(alex.getId())).as("only once").hasSize(1);
    }

    /** Starts a one-problem coding round for {@code name}, answers it in 60 s and ends it with {@code score}. */
    @Test
    void anInterviewInProgressSaysWhereItStands() throws Exception
    {
        Interview started = start(InterviewMode.ONE_ON_ONE);
        Long id = started.getId();
        mvc.perform(get("/api/interviews").param("status", "IN_PROGRESS"))
                .andExpect(jsonPath("$[0].currentQuestion.number").value(0))
                .andExpect(jsonPath("$[0].currentQuestion.title").doesNotExist());

        // The introduction answered, then the first main question with a follow-up on it.
        decide(NextAction.NEXT_QUESTION, 6, "");
        service.answer(id, AnswerCommand.of("Hi, I'm Alex.", 20));
        decide(NextAction.FOLLOW_UP, 7, "Why that design?");
        service.answer(id, AnswerCommand.of("A hash map and a list.", 40));

        mvc.perform(get("/api/interviews").param("status", "IN_PROGRESS"))
                .andExpect(jsonPath("$[0].mainQuestions").value(started.mainQuestions()))
                .andExpect(jsonPath("$[0].answeredMainQuestions").value(1))
                .andExpect(jsonPath("$[0].plannedMinutes").value(started.plannedMinutes()))
                .andExpect(jsonPath("$[0].answeringSeconds").value(60))
                .andExpect(jsonPath("$[0].currentQuestion.number").value(1))
                // A standard question has no title, only its text.
                .andExpect(jsonPath("$[0].currentQuestion.title").doesNotExist())
                .andExpect(jsonPath("$[0].currentQuestion.followUps").value(1))
                // The main question, not the follow-up being answered.
                .andExpect(jsonPath("$[0].currentQuestion.question").value(started.getPlan().get(1).getText()));

        service.end(id);
        mvc.perform(get("/api/interviews"))
                .andExpect(jsonPath("$[0].currentQuestion").doesNotExist());
    }

    @Test
    void aCodingRoundDropsFocusTopicsThatNarrowNothing()
    {
        // "DSA" covers every coding problem, so only Graphs is kept and shown in the report.
        Interview started = service.start(new StartCommand(alex.getId(), null, null, company.getId(),
                InterviewMode.ONE_ON_ONE, new RoundRequest(null, null, List.of("DSA", "Graphs")),
                new FormatRequest(RoundType.CODING, 1, null), null));
        assertThat(started.getFocusTopics()).containsExactly("Graphs");
        assertThat(started.getPlan().getFirst().getProblem().title()).isEqualTo("Beta Graphs");
    }

    @Test
    void aCodingRoundWithoutFocusTopicsScoresItsProblemUnderItsTopicInTheReport() throws Exception
    {
        // No focus topics: the report still shows Alpha Trees under its main concept's topic, as the dashboard does,
        // with the problem's overall score (9), not the first explanation's 7.
        Long id = service.start(new StartCommand(alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, 1, null), null)).getId();
        decide(NextAction.FOLLOW_UP, 7, "Can you code it?");
        service.answer(id, AnswerCommand.of("I'd recurse on both subtrees.", 60));
        decide(NextAction.END, 9, "");
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(
                List.of(new QuestionScore(1, 9, "Solid.")), "ok", List.of("a"), List.of("b")));
        Interview done = service.answer(id, AnswerCommand.of("Here it is.", 60));
        assertThat(done.getFocusTopics()).isEmpty();

        mvc.perform(get("/api/interviews/" + id))
                .andExpect(jsonPath("$.topicResults.length()").value(1))
                .andExpect(jsonPath("$.topicResults[0].topic").value(com.mockinterviewer.problem.Concept.TREE.topic()))
                .andExpect(jsonPath("$.topicResults[0].questions").value(1))
                .andExpect(jsonPath("$.topicResults[0].answered").value(1))
                .andExpect(jsonPath("$.topicResults[0].averageScore").value(9.0))
                .andExpect(jsonPath("$.topicResults[0].minScore").value(9))
                .andExpect(jsonPath("$.topicResults[0].maxScore").value(9));
    }

    private Interview playOneProblem(Long candidateId, int score)
    {
        Long id = service.start(new StartCommand(
                candidateId, null, null, company.getId(), InterviewMode.ONE_ON_ONE, RoundRequest.NONE,
                new FormatRequest(RoundType.CODING, 1, null), null)).getId();
        decide(NextAction.END, score, "");
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(
                List.of(new QuestionScore(1, score, "ok")), "ok", List.of("a"), List.of("b")));
        return service.answer(id, AnswerCommand.of("My answer.", 60));
    }

    /** What the mocked AI writes up for a catalog problem: titled as asked, spoken "Spoken <title>.". */
    private static List<CodingProblem> writeUps(List<InterviewAi.CatalogRequest> requests)
    {
        return requests.stream().map(r ->
        {
            CodingProblem p = problem(r.title(), "Spoken " + r.title() + ".", ProblemLanguage.JAVA);
            return new CodingProblem(p.topic(), r.title(), p.spokenPrompt(), p.statement(), p.examples(),
                    p.constraints(), p.signature(), p.language(), p.tests(), p.compare(), p.referenceSolution());
        }).toList();
    }

    private static CodingProblem problem(String topic, String spoken, ProblemLanguage language)
    {
        return new CodingProblem(topic, topic + " problem", spoken, "Given `root`, return its depth.",
                List.of(new ProblemExample("root = [3,9,20]", "2", "",
                        new Diagram(DiagramKind.BINARY_TREE, "[3,9,20]"))),
                List.of("1 <= n <= 10^4"),
                new CodeSignature("Solution", List.of(new CodeMethod("maxDepth",
                        List.of(new CodeParameter("root", ValueType.TREE_NODE)), ValueType.INT))),
                language, List.of(new ProblemTest("[[3,9,20]]", "2", false), new ProblemTest("[[1]]", "1", true)),
                CompareMode.EXACT, MAX_DEPTH);
    }

    @Test
    void submittedCodeIsRunAgainstEveryTestAndRunOnlyUsesTheExamples() throws Exception
    {
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, 1, null), null));
        Long questionId = started.getPlan().getFirst().getId();

        mvc.perform(post("/api/interviews/" + started.getId() + "/questions/" + questionId + "/run")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"JAVA\",\"source\":" + json(MAX_DEPTH.replace("1 +", "2 +")) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.cases[0].input").value("root = [3,9,20]"))
                .andExpect(jsonPath("$.cases[0].output").value("4"));
        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(jsonPath("$.questions[0].problem.tests.length()").value(1))
                .andExpect(jsonPath("$.questions[0].problem.referenceSolution").doesNotExist());

        decide(NextAction.END, 8, "");
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(List.of(new QuestionScore(1, 8, "Good.")), "Good.", List.of("a"), List.of("b")));
        Interview done = service.answer(started.getId(), new AnswerCommand(null, "", 60, null,
                new InterviewService.CodeUpload(CodeLanguage.JAVA, MAX_DEPTH)));
        TurnCode code = done.getTurns().getFirst().getCode();
        assertThat(code.getTestsPassed()).isEqualTo(2);
        assertThat(code.getTestsTotal()).isEqualTo(2);
        assertThat(code.getTestSummary()).isEqualTo("All 2 tests passed (1 example, 1 hidden).");
    }

    @Test
    void aRepeatedAnswerIsAppliedOnceAndAnOutOfDateOneConflicts() throws Exception
    {
        Interview started = start(InterviewMode.ONE_ON_ONE);
        Long id = started.getId();
        Long intro = started.getTurns().getFirst().getId();
        decide(NextAction.FOLLOW_UP, 6, "Why Java?");

        service.answer(id, new AnswerCommand(intro, "I'm Alex.", 20, null, null));
        Interview again = service.answer(id, new AnswerCommand(intro, " I'm Alex. ", 20, null, null));

        assertThat(again.getTurns()).as("the retry answered nothing new").hasSize(2);
        verify(ai, times(1)).nextTurn(any(), any(), anyBoolean(), anyBoolean());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":" + intro + ",\"answer\":\"Something else\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("already been answered")));
        assertThatThrownBy(() -> service.skip(id, intro, 5)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.skip(id, -1L, 5)).isInstanceOf(ConflictException.class);

        Long followUp = again.getTurns().getLast().getId();
        service.skip(id, followUp, 5);
        Interview skippedTwice = service.skip(id, followUp, 5);
        assertThat(skippedTwice.getTurns()).hasSize(3);
        assertThat(skippedTwice.getTurns().get(1).isSkipped()).isTrue();
        assertThat(skippedTwice.getTurns().getLast().getQuestion()).isEqualTo(PLAN.get(1));
    }

    /** Hands-free auto-submit and a click at once, or a second tab: only one answer is ever scored and applied. */
    @Test
    void aSecondAnswerWhileTheFirstIsBeingScoredIsRefused() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        CountDownLatch scoring = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean())).thenAnswer(inv ->
        {
            scoring.countDown();
            release.await(30, TimeUnit.SECONDS);
            return new TurnDecision(6, "ok", NextAction.FOLLOW_UP, "Why Java?");
        });
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try
        {
            Future<Interview> first = pool.submit(() -> service.answer(id, AnswerCommand.of("I'm Alex.", 20)));
            assertThat(scoring.await(10, TimeUnit.SECONDS)).isTrue();
            try
            {
                mvc.perform(post("/api/interviews/" + id + "/answers").contentType(MediaType.APPLICATION_JSON)
                                .content("{\"answer\":\"I'm Alex.\"}"))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("still processing")));
            }
            finally
            {
                release.countDown();
            }
            assertThat(first.get(10, TimeUnit.SECONDS).getTurns()).hasSize(2);
        }
        finally
        {
            pool.shutdownNow();
        }
        verify(ai, times(1)).nextTurn(any(), any(), anyBoolean(), anyBoolean());
        assertThat(service.get(id).getTurns()).hasSize(2);
    }

    @Test
    void anInterviewOverTheTokenCapEndsWithTheFinalEvaluation()
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        // As InterviewAi does after each call: this one pushes the interview past app.ai.max-tokens-per-interview.
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean())).thenAnswer(inv ->
        {
            inv.getArgument(0, Interview.class).recordAiUsage(new TokenUsage(1_000, 500, 4_999_000, 0));
            return new TurnDecision(7, "ok", NextAction.FOLLOW_UP, "Tell me more?");
        });

        Interview after = service.answer(id, AnswerCommand.of("I'm Alex.", 20));

        assertThat(after.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        assertThat(after.getTurns()).as("no follow-up asked").hasSize(1);
        assertThat(after.getTurns().getFirst().getScore()).as("the last answer is still scored").isEqualTo(7);
        assertThat(after.getAiUsage().totalTokens()).isEqualTo(5_000_500);
        verify(ai).finalEvaluation(any());
    }

    private static String json(String s) throws Exception
    {
        return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(s);
    }

    @Test
    void anInterviewAbandonedAtTheFirstQuestionCanStillBeReattempted()
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        assertThatThrownBy(() -> service.reattempt(id)).as("still in progress").isInstanceOf(BadRequestException.class);

        Interview abandoned = service.end(id);
        assertThat(abandoned.getStatus()).isEqualTo(InterviewStatus.ABANDONED);
        assertThat(abandoned.getOverallScore()).isNull();
        assertThat(abandoned.canBeReattempted()).isTrue();

        Interview retake = service.reattempt(id);
        assertThat(retake.getPlan()).as("without the introduction").hasSize(2);
        assertThat(retake.getTurns()).singleElement().extracting(InterviewTurn::getQuestion).isEqualTo(PLAN.get(1));
    }

    @Test
    @SuppressWarnings("unchecked")
    void focusTopicsAreNormalisedAndEachMainQuestionIsAssignedOne() throws Exception
    {
        // "dsa" and "DSA" are the same catalog topic; "spring  boot" matches the catalog's "Spring Boot".
        Interview started = start(InterviewMode.ONE_ON_ONE,
                new RoundRequest(" Round 2 ", "Deep dive, no puzzles.", List.of("dsa", "spring  boot", "DSA", " ")));

        assertThat(started.getRoundName()).isEqualTo("Round 2");
        assertThat(started.getFocusTopics()).containsExactly("Data Structures & Algorithms", "Spring Boot");
        ArgumentCaptor<List<PlanSlot>> slots = ArgumentCaptor.forClass(List.class);
        verify(ai).planInterview(eq(started), slots.capture());
        assertThat(slots.getValue()).extracting(PlanSlot::topic)
                .containsExactly(null, "Data Structures & Algorithms", "Spring Boot");
        // The plan's labels are the topics themselves (not Claude's), so per-topic results add up.
        assertThat(started.getPlan()).extracting(InterviewQuestion::getTopic)
                .containsExactly("Introduction", "Data Structures & Algorithms", "Spring Boot");

        decide(NextAction.NEXT_QUESTION, 5, "");
        service.answer(started.getId(), AnswerCommand.of("Hi, I'm Alex.", 10));
        decide(NextAction.FOLLOW_UP, 8, "What about eviction?");
        service.answer(started.getId(), AnswerCommand.of("A hash map plus a linked list.", 10));
        service.skip(started.getId(), null, 5);

        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(jsonPath("$.roundName").value("Round 2"))
                .andExpect(jsonPath("$.roundDescription").value("Deep dive, no puzzles."))
                .andExpect(jsonPath("$.focusTopics.length()").value(2))
                .andExpect(jsonPath("$.topicResults[0].topic").value("Data Structures & Algorithms"))
                .andExpect(jsonPath("$.topicResults[0].answered").value(1))
                // One score per question, not per turn: not yet given an overall score, it is the main answer's 8
                // (the skipped follow-up doesn't pull it to 0).
                .andExpect(jsonPath("$.topicResults[0].averageScore").value(8.0))
                .andExpect(jsonPath("$.topicResults[0].minScore").value(8))
                .andExpect(jsonPath("$.topicResults[0].maxScore").value(8))
                .andExpect(jsonPath("$.topicResults[1].averageScore").doesNotExist())
                .andExpect(jsonPath("$.topicResults[1].minScore").doesNotExist())
                .andExpect(jsonPath("$.topicResults[1].maxScore").doesNotExist());

        // Reattempts practise the same round.
        service.end(started.getId());
        Interview retake = service.reattempt(started.getId());
        assertThat(retake.getRoundName()).isEqualTo("Round 2");
        assertThat(retake.getFocusTopics()).containsExactly("Data Structures & Algorithms", "Spring Boot");
    }

    @Test
    void aRoundWithoutTopicsLeavesTheAreasToClaude()
    {
        Interview started = start(InterviewMode.ONE_ON_ONE, new RoundRequest("System design round", null, null));

        assertThat(started.getRoundName()).isEqualTo("System design round");
        assertThat(started.getFocusTopics()).isEmpty();
        assertThat(started.getPlan()).extracting(InterviewQuestion::getTopic)
                .containsExactly("Introduction", "Caching", "Leadership");
    }

    @Test
    void roundProblemsAreReportedWithTheOtherFieldErrors() throws Exception
    {
        // max-questions=2 here, so at most 2 topics.
        mvc.perform(multipart("/api/interviews")
                        .param("candidateId", String.valueOf(alex.getId()))
                        .param("companyId", String.valueOf(company.getId()))
                        .param("mode", "ONE_ON_ONE")
                        .param("roundName", "x".repeat(101))
                        .param("topics", "Kafka", "Redis", "Docker"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.roundName").exists())
                .andExpect(jsonPath("$.errors.topics").value(containsString("at most 2")));
        verify(ai, never()).planInterview(any(), any());
    }

    @Test
    void aSingleTopicContainingCommasStaysOneTopic() throws Exception
    {
        mvc.perform(multipart("/api/interviews")
                        .param("candidateId", String.valueOf(alex.getId()))
                        .param("companyId", String.valueOf(company.getId()))
                        .param("mode", "ONE_ON_ONE")
                        .param("topics", "observability (logs, metrics, tracing)"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.focusTopics.length()").value(1))
                .andExpect(jsonPath("$.focusTopics[0]").value("Observability (Logs, Metrics, Tracing)"));
    }

    @Test
    void slotTopicsAreContiguousBlocksWithEarlierTopicsTakingTheRemainder()
    {
        assertThat(InterviewService.slotTopics(List.of("A", "B", "C"), 5)).containsExactly("A", "A", "B", "B", "C");
        assertThat(InterviewService.slotTopics(List.of("A"), 3)).containsExactly("A", "A", "A");
        assertThat(InterviewService.slotTopics(List.of(), 3)).isEmpty();
    }

    /** Through HTTP, so the response is built after the transaction, as in production. */
    @Test
    void endingAndSkippingWithoutAnyAiCallStillReturnTheInterview() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        mvc.perform(post("/api/interviews/" + id + "/end"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ABANDONED"))
                .andExpect(jsonPath("$.companyName").value(company.getName()));

        Long retakeId = service.reattempt(id).getId();
        mvc.perform(post("/api/interviews/" + retakeId + "/skip"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interviewers[0].name").exists())
                .andExpect(jsonPath("$.questions[0].status").value("SKIPPED"))
                .andExpect(jsonPath("$.questions[1].status").value("CURRENT"));
    }

    @Test
    void whiteboardQuestionsAreFlaggedInThePlanAndCopiedByReattempts() throws Exception
    {
        when(ai.planInterview(any(), any())).thenReturn(List.of(
                new PlannedQuestion("Hello", PLAN.get(0), true), // never on the introduction
                new PlannedQuestion("Caching", PLAN.get(1), true),
                new PlannedQuestion("Leadership", PLAN.get(2), false)));
        Interview started = start(InterviewMode.ONE_ON_ONE);
        assertThat(started.getPlan()).extracting(InterviewQuestion::isWhiteboard).containsExactly(false, true, false);

        decide(NextAction.NEXT_QUESTION, 6, "");
        Interview i = service.answer(started.getId(), AnswerCommand.of("Hi, I'm Alex.", 30));
        assertThat(i.getTurns().getLast().isWhiteboardRequested()).isTrue();
        mvc.perform(get("/api/interviews/" + i.getId()))
                .andExpect(jsonPath("$.turns[0].whiteboardRequested").value(false))
                .andExpect(jsonPath("$.turns[1].whiteboardRequested").value(true));

        service.end(i.getId());
        Interview again = service.reattempt(i.getId());
        assertThat(again.getPlan()).extracting(InterviewQuestion::isWhiteboard).containsExactly(true, false);
    }

    @Test
    void answersCarryTheWhiteboardAndADrawingAloneIsAnAnswer() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean()))
                .thenReturn(new TurnDecision(6, "ok", NextAction.FOLLOW_UP, "Add a cache to your diagram?", true));
        String board = java.util.Base64.getEncoder().encodeToString(PNG);

        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"Here is my design.\",\"whiteboard\":{\"png\":\"" + board
                                + "\",\"scene\":\"{}\",\"outline\":\"Boxes: API, DB\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[0].whiteboardUrl").value(containsString("/whiteboard.png")))
                .andExpect(jsonPath("$.turns[1].whiteboardRequested").value(true));

        Interview i = service.get(id);
        Long turnId = i.getTurns().getFirst().getId();
        mvc.perform(get("/api/interviews/" + id + "/turns/" + turnId + "/whiteboard.png"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(PNG));
        mvc.perform(get("/api/interviews/" + id + "/turns/" + turnId + "/whiteboard/scene"))
                .andExpect(status().isOk());

        // Only a drawing: accepted. Neither words nor a drawing: rejected. Not a PNG: rejected.
        decide(NextAction.NEXT_QUESTION, 5, "");
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"whiteboard\":{\"png\":\"bm90IGEgcG5n\"}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"whiteboard\":{\"png\":\"" + board + "\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[1].answer").value(InterviewService.WHITEBOARD_ONLY_ANSWER))
                .andExpect(jsonPath("$.turns[1].whiteboardUrl").exists());
    }

    /** A board only moved around since it was last sent adds nothing for the interviewer and isn't stored again. */
    @Test
    void aBoardShowingNothingNewIsNotStoredAgain() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean()))
                .thenReturn(new TurnDecision(6, "ok", NextAction.FOLLOW_UP, "Where does the cache go?", true));
        String board = java.util.Base64.getEncoder().encodeToString(PNG);
        String sameDrawing = "\",\"scene\":\"{}\",\"outline\":\"Components: API; DB\"}}";

        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"Here is my design.\",\"whiteboard\":{\"png\":\"" + board + sameDrawing))
                .andExpect(status().isOk());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"In front of the DB.\",\"whiteboard\":{\"png\":\"" + board + sameDrawing))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[1].whiteboardUrl").doesNotExist());
        // With no words, the drawing is the answer and stays.
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"whiteboard\":{\"png\":\"" + board + sameDrawing))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[2].whiteboardUrl").exists());
        // Something new on it: stored.
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"Added a cache.\",\"whiteboard\":{\"png\":\"" + board
                                + "\",\"scene\":\"{}\",\"outline\":\"Components: API; Cache; DB\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[3].whiteboardUrl").exists());
    }

    @Test
    void codeQuestionsAreFlaggedInThePlanAndCopiedByReattempts() throws Exception
    {
        when(ai.planInterview(any(), any())).thenReturn(List.of(
                new PlannedQuestion("Hello", PLAN.get(0), false, CodeEditor.PYTHON), // never on the introduction
                new PlannedQuestion("Caching", PLAN.get(1), false, CodeEditor.SQL),
                new PlannedQuestion("Leadership", PLAN.get(2), true, CodeEditor.JAVA))); // the whiteboard wins
        Interview started = start(InterviewMode.ONE_ON_ONE);
        assertThat(started.getPlan()).extracting(InterviewQuestion::getCodeLanguage)
                .containsExactly(null, CodeLanguage.SQL, null);

        decide(NextAction.NEXT_QUESTION, 6, "");
        Interview i = service.answer(started.getId(), AnswerCommand.of("Hi, I'm Alex.", 30));
        assertThat(i.getTurns().getLast().getCodeRequested()).isEqualTo(CodeLanguage.SQL);
        mvc.perform(get("/api/interviews/" + i.getId()))
                .andExpect(jsonPath("$.turns[0].codeRequested").doesNotExist())
                .andExpect(jsonPath("$.turns[1].codeRequested").value("SQL"))
                .andExpect(jsonPath("$.questions[1].codeLanguage").value("SQL"));

        service.end(i.getId());
        Interview again = service.reattempt(i.getId());
        assertThat(again.getPlan()).extracting(InterviewQuestion::getCodeLanguage)
                .containsExactly(CodeLanguage.SQL, null);
    }

    @Test
    void answersCarryCodeAndCodeAloneIsAnAnswer() throws Exception
    {
        Long id = start(InterviewMode.ONE_ON_ONE).getId();
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean())).thenReturn(new TurnDecision(6, "ok",
                NextAction.FOLLOW_UP, "Can you make it O(n)?", false, CodeEditor.PYTHON));

        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"Here is my solution.\",\"code\":{\"language\":\"PYTHON\","
                                + "\"source\":\"def f(xs):\\n    return sorted(xs)\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[0].code.language").value("PYTHON"))
                .andExpect(jsonPath("$.turns[0].code.source").value("def f(xs):\n    return sorted(xs)"))
                .andExpect(jsonPath("$.questions[0].code.language").value("PYTHON"))
                .andExpect(jsonPath("$.turns[1].codeRequested").value("PYTHON"));

        // The code goes to the AI with the answer.
        ArgumentCaptor<Interview> seen = ArgumentCaptor.forClass(Interview.class);
        verify(ai).nextTurn(seen.capture(), any(), anyBoolean(), anyBoolean());
        assertThat(seen.getValue().getTurns().getFirst().getCode().getSource()).contains("sorted(xs)");

        // Too long, or no language: rejected. Only code: accepted.
        decide(NextAction.NEXT_QUESTION, 5, "");
        String tooLong = "x".repeat(TurnCode.MAX_SOURCE_CHARS + 1);
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"code\":{\"language\":\"JAVA\",\"source\":\"" + tooLong + "\"}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"code\":{\"source\":\"select 1\"}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/interviews/" + id + "/answers").contentType("application/json")
                        .content("{\"answer\":\"\",\"code\":{\"language\":\"SQL\",\"source\":\"select 1\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turns[1].answer").value(InterviewService.CODE_ONLY_ANSWER))
                .andExpect(jsonPath("$.turns[1].code.language").value("SQL"));
    }

    @Test
    void theAiChoosesThePanelAndWhoAsksEachSlotFromTheWholeCompany()
    {
        Interviewer kai = interviewers.save(new Interviewer("Kai", "Principal Engineer", 15, "Kafka, streaming", "",
                null, company));
        when(ai.assignPanel(any(), any(), anyInt(), any())).thenReturn(new PanelAssignment("Kafka round", true, "",
                List.of(kai.getId()), List.of(kai.getId(), kai.getId(), kai.getId())));

        Interview started = start(InterviewMode.ONE_ON_ONE);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Interviewer>> roster = ArgumentCaptor.forClass(List.class);
        verify(ai).assignPanel(any(), roster.capture(), eq(1), eq(List.of()));
        assertThat(roster.getValue()).extracting(Interviewer::getName).containsExactly("Kai", "Priya", "Sam");
        assertThat(started.getInterviewers()).extracting(Interviewer::getName).containsExactly("Kai");
        assertThat(started.getPlan()).extracting(q -> q.getAskedBy().getName()).containsExactly("Kai", "Kai", "Kai");
    }

    @Test
    void aCompanyWithOneInterviewerStillAsksTheAiWhetherTheyFit()
    {
        Company solo = companies.save(new Company("Solo " + System.nanoTime(), "", "", "", null));
        interviewers.save(new Interviewer("Lee", "Engineer", 5, "", "", null, solo));

        Interview started = service.start(new StartCommand(
                alex.getId(), "Backend Engineer", null, solo.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, null, null));

        verify(ai).assignPanel(any(), any(), eq(1), any());
        assertThat(started.getInterviewers()).extracting(Interviewer::getName).containsExactly("Lee");
    }

    @Test
    void aRoundNobodyAtTheCompanyCanRunIsRefused()
    {
        Company hrOnly = companies.save(new Company("HR Only " + System.nanoTime(), "", "", "", null));
        Interviewer kavitha = interviewers.save(new Interviewer("Kavitha", "HR Business Partner", 10,
                "Behavioural interviewing", "", null, hrOnly));
        when(ai.assignPanel(any(), any(), anyInt(), any())).thenReturn(new PanelAssignment("Only HR here", false,
                "a software architect", List.of(kavitha.getId()), List.of(kavitha.getId())));
        long before = interviews.count();

        assertThatThrownBy(() -> service.start(new StartCommand(
                alex.getId(), "Backend Engineer", null, hrOnly.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.SYSTEM_DESIGN, null, false), null)))
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors().get("companyId"))
                                .contains("Nobody at " + hrOnly.getName())
                                .contains("system design round")
                                .contains("a software architect"));
        verify(ai, never()).planInterview(any(), any());
        assertThat(interviews.count()).isEqualTo(before);
    }

    @Test
    void aCodingRoundCanBeGivenChosenProblems() throws Exception
    {
        // Delta Arrays is easy, so it would never be picked first; chosen, it is asked anyway, one problem only.
        Interview started = service.start(new StartCommand(
                alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, null, false, List.of("Delta Arrays")),
                null));
        assertThat(started.mainQuestions()).isEqualTo(1);
        assertThat(started.getPlan()).extracting(q -> q.getProblem().title()).containsExactly("Delta Arrays");

        // One chosen, two asked for: the other is picked as usual.
        Interview mixed = service.start(new StartCommand(alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE,
                RoundRequest.NONE, new FormatRequest(RoundType.CODING, 2, false, List.of("gamma-heaps")), null));
        assertThat(mixed.getPlan()).extracting(q -> q.getProblem().title()).startsWith("Gamma Heaps").hasSize(2)
                .doesNotHaveDuplicates();

        assertThat(org.assertj.core.api.Assertions.catchThrowableOfType(com.mockinterviewer.common.ValidationException.class,
                () -> service.start(new StartCommand(
                        alex.getId(), null, null, company.getId(), InterviewMode.ONE_ON_ONE, RoundRequest.NONE,
                        new FormatRequest(RoundType.CODING, null, false, List.of("Omega Strings")), null)))
                .getErrors().get("problems")).contains("no coding problem called \"Omega Strings\"");
    }

    @Test
    void theCodingCatalogListsProblemsAndWritesAStatementOnRequest() throws Exception
    {
        mvc.perform(get("/api/problems"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].title").value("Alpha Trees"))
                .andExpect(jsonPath("$[0].concepts[0]").isNotEmpty())
                .andExpect(jsonPath("$[0].written").value(false))
                .andExpect(jsonPath("$[0].summary").doesNotExist())
                .andExpect(jsonPath("$[0].lastAttempt").doesNotExist());
        Long id = problems.catalogItems(null).getFirst().id();
        mvc.perform(get("/api/problems/" + id + "/statement")).andExpect(status().isNoContent());
        mvc.perform(post("/api/problems/" + id + "/statement"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Alpha Trees"))
                .andExpect(jsonPath("$.referenceSolution").doesNotExist());
        mvc.perform(get("/api/problems")).andExpect(jsonPath("$[0].written").value(true))
                .andExpect(jsonPath("$[0].summary").isNotEmpty())
                .andExpect(jsonPath("$[1].summary").doesNotExist());
        mvc.perform(get("/api/problems/" + id + "/statement")).andExpect(status().isOk());
    }

    private Interview start(InterviewMode mode)
    {
        return start(mode, RoundRequest.NONE);
    }

    private Interview start(InterviewMode mode, RoundRequest round)
    {
        // With the introduction (no longer the default), as most of these tests were written for.
        return service.start(new StartCommand(alex.getId(), "Backend Engineer", null, company.getId(), mode, round,
                new FormatRequest(null, null, true), null));
    }

    private void decide(NextAction action, int score, String followUp)
    {
        when(ai.nextTurn(any(), any(), anyBoolean(), anyBoolean()))
                .thenReturn(new TurnDecision(score, "ok", action, followUp));
    }

    private Candidate candidate(String name)
    {
        return candidates.save(new Candidate(name, new ResumeUpload("cv.txt", "text/plain", resumeBytes()),
                new String(resumeBytes(), StandardCharsets.UTF_8)));
    }

    private Candidate sam()
    {
        return candidates.findAll().stream().filter(c -> c.getName().equals("Sam")).findFirst()
                .orElseGet(() -> candidate("Sam"));
    }

    private static byte[] resumeBytes()
    {
        return "Alex - backend engineer, 5 years of Java and Spring, built payment APIs and led a migration."
                .getBytes(StandardCharsets.UTF_8);
    }
}
