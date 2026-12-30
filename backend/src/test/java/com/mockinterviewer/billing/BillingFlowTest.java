package com.mockinterviewer.billing;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.InterviewPlan;
import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.PanelAssignment;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.AiOutputs.QuestionScore;
import com.mockinterviewer.ai.AiOutputs.StudyGuide;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.ai.AiProvider;
import com.mockinterviewer.ai.AiResult;
import com.mockinterviewer.ai.AiUsageContext;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.UsageSource;
import com.mockinterviewer.billing.BillingDtos.InterviewUsageDetail;
import com.mockinterviewer.billing.BillingDtos.UsageDashboard;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.candidate.ResumeUpload;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.interview.InterviewService;
import com.mockinterviewer.interview.InterviewService.AnswerCommand;
import com.mockinterviewer.interview.InterviewService.RoundRequest;
import com.mockinterviewer.interview.InterviewService.StartCommand;
import com.mockinterviewer.interview.InterviewTurn;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * The token ledger against an in-memory DB, with the real {@code InterviewAi} over a fake provider that reports
 * usage the way the vendors' providers do (through the listener, before the output is checked).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:billingtest;DB_CLOSE_DELAY=-1",
        "app.ai.max-questions=1",
        "app.ai.max-follow-ups=1"
})
@AutoConfigureMockMvc
@RequiredArgsConstructor
class BillingFlowTest
{

    private static final TokenUsage USAGE = new TokenUsage(100, 20, 300, 0);

    private final BillingService billing;
    private final AiUsageRepository records;
    private final InterviewService service;
    private final InterviewRepository interviews;
    private final CompanyRepository companies;
    private final InterviewerRepository interviewers;
    private final CandidateRepository candidates;
    private final MockMvc mvc;

    private final Map<Class<?>, Object> replies = new HashMap<>();
    private Company company;

    @MockitoBean AiProvider provider;

    @BeforeEach
    void setUp()
    {
        records.deleteAll();
        interviews.deleteAll();
        candidates.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        company = companies.save(new Company("Acme", "Tech", "", "", null));
        Interviewer priya = interviewers.save(new Interviewer("Priya", "Staff Engineer", 12, "Java", "", null, company));
        replies.put(PanelAssignment.class, new PanelAssignment("Java round", true, "", List.of(priya.getId()),
                List.of(priya.getId())));
        replies.put(InterviewPlan.class, new InterviewPlan(List.of(new PlannedQuestion("Caching", "Design a cache?"))));
        replies.put(TurnDecision.class, new TurnDecision(7, "ok", NextAction.FOLLOW_UP, "Eviction?"));
        replies.put(FinalEvaluation.class, new FinalEvaluation(List.of(new QuestionScore(1, 7, "")), "Good.",
                List.of(), List.of()));
        replies.put(StudyGuide.class, new StudyGuide("Use an LRU.", List.of()));
        when(provider.structured(any(), any(), any(), any(), any())).thenAnswer(inv ->
        {
            AiAction action = inv.getArgument(1);
            billing.used(action, "Claude", "claude-test", USAGE);
            Object reply = replies.get((Class<?>) inv.getArgument(0));
            if (reply == null)
            {
                throw new AiResponseException("unusable");
            }
            return new AiResult<>(reply, USAGE);
        });
    }

    @Test
    void everyCallIsRecordedAgainstItsInterviewQuestionAndTurnAndOutlivesTheInterview() throws Exception
    {
        Interview started = start();
        List<AiUsageRecord> planning = records.findAll();
        assertThat(planning).extracting(AiUsageRecord::getAction)
                .containsExactlyInAnyOrder(AiAction.CHOOSE_PANEL, AiAction.PLAN_QUESTIONS);
        assertThat(planning).filteredOn(r -> r.getAction() == AiAction.PLAN_QUESTIONS).singleElement().satisfies(r ->
        {
            assertThat(r.getInterviewId()).as("linked once saved").isEqualTo(started.getId());
            assertThat(r.getOriginalInterviewId()).isEqualTo(started.getId());
            assertThat(r.getAttempt()).isEqualTo(1);
            assertThat(r.getAction()).isEqualTo(AiAction.PLAN_QUESTIONS);
            assertThat(r.getModel()).isEqualTo("claude-test");
            assertThat(r.getInterviewLabel()).isEqualTo("Acme · Backend Engineer");
            assertThat(r.getQuestionId()).isNull();
        });

        InterviewTurn main = started.getTurns().getFirst();
        InterviewQuestion question = started.getPlan().getFirst();
        Interview afterMain = service.answer(started.getId(), AnswerCommand.of("An LRU cache.", 30));
        InterviewTurn followUp = afterMain.getTurns().getLast();
        replies.put(TurnDecision.class, new TurnDecision(6, "ok", NextAction.END, ""));
        service.answer(started.getId(), AnswerCommand.of("Least recently used.", 20));
        service.followUpStudyGuide(started.getId(), followUp.getId());

        long perCall = USAGE.totalTokens();
        InterviewUsageDetail detail = billing.forInterview(started.getId());
        // panel, plan, two answers scored, final evaluation, one study guide
        assertThat(detail.totals().calls()).isEqualTo(6);
        assertThat(detail.totals().totalTokens()).isEqualTo(6 * perCall);
        assertThat(detail.turnTokens()).containsEntry(main.getId(), perCall)
                .containsEntry(followUp.getId(), 2 * perCall);
        assertThat(detail.questionTokens()).containsEntry(question.getId(), 3 * perCall);

        service.delete(started.getId());
        assertThat(records.findAll()).hasSize(6).allSatisfy(r -> assertThat(r.isInterviewDeleted()).isTrue());
        mvc.perform(get("/api/billing/interviews/" + started.getId()))
                .andExpect(jsonPath("$.totals.calls").value(6));
        mvc.perform(get("/api/billing/usage?days=7"))
                .andExpect(jsonPath("$.interviews[0].deleted").value(true))
                .andExpect(jsonPath("$.interviews[0].label").value("Acme · Backend Engineer"));
    }

    @Test
    void tokensOfAFailedRequestAreStillCounted() throws Exception
    {
        replies.remove(InterviewPlan.class);
        assertThatThrownBy(this::start).isInstanceOf(AiResponseException.class);

        assertThat(interviews.findAll()).isEmpty();
        assertThat(records.findAll()).as("the panel choice and the failed plan").hasSize(2).allSatisfy(r ->
        {
            assertThat(r.getSource()).isEqualTo(UsageSource.INTERVIEW);
            assertThat(r.getInterviewId()).isNull();
        });
        assertThat(billing.dashboard(7).interviews()).singleElement()
                .satisfies(i -> assertThat(i.label()).isEqualTo("Interviews that didn't start"));
    }

    @Test
    void theDashboardSplitsEachDayBySourceAndCountsNikolaisConversations()
    {
        AiUsageContext.with(AiUsageContext.Tag.nikolai("c1"), () -> record(AiAction.ASSISTANT_CHAT));
        AiUsageContext.with(AiUsageContext.Tag.nikolai("c1"), () -> record(AiAction.ASSISTANT_CHAT));
        AiUsageContext.with(AiUsageContext.Tag.nikolai("c2"), () -> record(AiAction.ASSISTANT_CHAT));
        AiUsageContext.with(AiUsageContext.Tag.catalog(), () -> record(AiAction.WRITE_CODING_PROBLEMS));
        record(AiAction.EVALUATE_ANSWER);

        UsageDashboard dashboard = billing.dashboard(7);
        long perCall = USAGE.totalTokens();
        assertThat(dashboard.days()).hasSize(7);
        assertThat(dashboard.days().getFirst().calls()).isZero();
        assertThat(dashboard.days().getLast()).satisfies(d ->
        {
            assertThat(d.date()).isEqualTo(LocalDate.now());
            assertThat(d.nikolai()).isEqualTo(3 * perCall);
            assertThat(d.other()).as("catalog and untagged").isEqualTo(2 * perCall);
            assertThat(d.interviews()).isZero();
        });
        assertThat(dashboard.nikolai().conversations()).isEqualTo(2);
        assertThat(dashboard.nikolai().totals().calls()).isEqualTo(3);
        assertThat(dashboard.models()).singleElement().satisfies(m ->
                assertThat(m.totals().totalTokens()).isEqualTo(5 * perCall));
        assertThat(dashboard.totals().cacheReadTokens()).isEqualTo(5 * USAGE.cacheReadTokens());
        assertThatThrownBy(() -> billing.dashboard(0)).hasMessageContaining("between");
    }

    private Object record(AiAction action)
    {
        billing.used(action, "Claude", "claude-test", USAGE);
        return null;
    }

    private Interview start()
    {
        return service.start(new StartCommand(alex().getId(), "Backend Engineer", null, company.getId(),
                InterviewMode.ONE_ON_ONE, RoundRequest.NONE, null, null));
    }

    private Candidate alex()
    {
        return candidates.findAll().stream().filter(c -> c.getName().equals("Alex")).findFirst()
                .orElseGet(() -> candidates.save(new Candidate("Alex", new ResumeUpload("cv.txt", "text/plain",
                        "Alex - backend engineer, 8 years of Java".getBytes(StandardCharsets.UTF_8)),
                        "Alex - backend engineer, 8 years building large distributed systems in Java.")));
    }
}
