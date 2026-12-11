package com.mockinterviewer.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mockinterviewer.ai.AiOutputs.FinalEvaluation;
import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.PhaseScore;
import com.mockinterviewer.ai.AiOutputs.QuestionScore;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.candidate.ResumeUpload;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.design.DesignAttemptRepository;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.interview.InterviewService.AnswerCommand;
import com.mockinterviewer.interview.InterviewService.FormatRequest;
import com.mockinterviewer.interview.InterviewService.RoundRequest;
import com.mockinterviewer.interview.InterviewService.StartCommand;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerRepository;
import com.mockinterviewer.problem.AttemptStatus;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** A system design round end to end against an in-memory DB, with the AI mocked out. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:designflow;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@RequiredArgsConstructor
class SystemDesignFlowTest
{

    private final InterviewService service;
    private final InterviewRepository interviews;
    private final CompanyRepository companies;
    private final InterviewerRepository interviewers;
    private final CandidateRepository candidates;
    private final DesignAttemptRepository designAttempts;
    private final DesignService designs;
    private final MockMvc mvc;

    private Company company;

    @MockitoBean InterviewAi ai;

    @BeforeEach
    void setUp()
    {
        interviews.deleteAll();
        candidates.deleteAll();
        designAttempts.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        company = companies.save(new Company("Initech " + System.nanoTime(), "Tech", "", "", null));
        interviewers.save(new Interviewer("Priya Raman", "Staff Engineer", 12, "Distributed systems", "", null, company));
        interviewers.save(new Interviewer("Tom Berg", "Principal Engineer", 15, "Storage", "", null, company));
    }

    @Test
    void startsFromTheCatalogWithNoAiCallAndKeepsTheBriefHidden() throws Exception
    {
        Interview started = start(RoundRequest.NONE);

        verify(ai, never()).planInterview(any(), any());
        verify(ai, never()).assignPanel(any(), any(), anyInt(), any());
        assertThat(started.getRoundType()).isEqualTo(RoundType.SYSTEM_DESIGN);
        assertThat(started.mainQuestions()).isEqualTo(1);
        InterviewQuestion q = started.getPlan().getFirst();
        assertThat(q.getDesign()).isNotNull();
        assertThat(q.getText()).startsWith("Hi Alex, I'm ").endsWith(q.getDesign().prompt());
        assertThat(q.isWhiteboard()).as("scoping comes before drawing").isFalse();
        assertThat(started.getTurns().getFirst().getPhase()).isEqualTo(DesignPhase.SCOPE);

        mvc.perform(get("/api/interviews/" + started.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roundType").value("SYSTEM_DESIGN"))
                .andExpect(jsonPath("$.turns[0].phase").value("SCOPE"))
                .andExpect(jsonPath("$.questions[0].design.title").value(q.getDesign().title()))
                .andExpect(jsonPath("$.questions[0].design.scale").isEmpty())
                .andExpect(jsonPath("$.questions[0].design.deepDives").isEmpty());
    }

    @Test
    void runsThePhasesInOrderAndScoresByPhase() throws Exception
    {
        Interview started = start(RoundRequest.NONE);
        Long id = started.getId();

        // Scope done: the AI advances and asks for the design.
        designTurn(TurnDecision.design(7, "Good questions.", NextAction.FOLLOW_UP, true, "Sketch the design for me."));
        Interview i = service.answer(id, AnswerCommand.of("100M links a day, reads dominate, 5 years.", 120));
        InterviewTurn high = i.getTurns().getLast();
        assertThat(high.getPhase()).isEqualTo(DesignPhase.HIGH_LEVEL);
        assertThat(high.getQuestion()).isEqualTo("Sketch the design for me.");
        assertThat(high.isWhiteboardRequested()).as("the board opens with the design").isTrue();

        // The AI tries to finish early: code moves one phase on instead, with its own line.
        designTurn(TurnDecision.design(6, "Fine.", NextAction.END, false, ""));
        i = service.answer(id, AnswerCommand.of("API servers, a key-value store and a cache.", 300));
        InterviewTurn deep = i.getTurns().getLast();
        assertThat(deep.getPhase()).isEqualTo(DesignPhase.DEEP_DIVE);
        assertThat(deep.getQuestion()).isNotBlank();
        assertThat(i.getStatus()).isEqualTo(InterviewStatus.IN_PROGRESS);

        // Staying in a phase keeps it.
        designTurn(TurnDecision.design(7, "Ok.", NextAction.FOLLOW_UP, false, "Why base62?"));
        i = service.answer(id, AnswerCommand.of("Base62 of a unique ID.", 200));
        assertThat(i.getTurns().getLast().getPhase()).isEqualTo(DesignPhase.DEEP_DIVE);

        designTurn(TurnDecision.design(7, "Ok.", NextAction.FOLLOW_UP, true, "Where are the bottlenecks?"));
        i = service.answer(id, AnswerCommand.of("Short, dense and not guessable with a shuffle.", 90));
        assertThat(i.getTurns().getLast().getPhase()).isEqualTo(DesignPhase.WRAP_UP);
        assertThat(i.getTurns().getLast().isWhiteboardRequested()).isFalse();

        // From the wrap-up the problem may finish.
        designTurn(TurnDecision.design(8, "Good.", NextAction.END, false, ""));
        when(ai.finalEvaluation(any())).thenReturn(new FinalEvaluation(List.of(new QuestionScore(1, 7, "Solid.")),
                "Solid design.", List.of("Scoped well"), List.of("Go deeper on storage"),
                List.of(new PhaseScore(DesignPhase.SCOPE, 8, "Asked the right things."),
                        new PhaseScore(DesignPhase.HIGH_LEVEL, 7, "Sound outline."),
                        new PhaseScore(DesignPhase.DEEP_DIVE, 6, "Some depth."),
                        new PhaseScore(DesignPhase.WRAP_UP, -1, "")),
                List.of("Skipped estimates", " ")));
        i = service.answer(id, AnswerCommand.of("The cache and the ID service.", 60));

        assertThat(i.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        assertThat(i.getOverallScore()).isEqualTo(70);
        DesignReview review = i.getDesignReview();
        assertThat(review.phases()).extracting(DesignReview.PhaseReview::phase).containsExactly(DesignPhase.values());
        assertThat(review.phases()).extracting(DesignReview.PhaseReview::score).containsExactly(8, 7, 6, null);
        assertThat(review.redFlags()).containsExactly("Skipped estimates");
        assertThat(designs.attemptsOf(alex().getId())).singleElement()
                .satisfies(a ->
                {
                    assertThat(a.getStatus()).isEqualTo(AttemptStatus.ANSWERED);
                    assertThat(a.getScore()).isEqualTo(7);
                });

        // Once it's over, the brief is shown in the report.
        mvc.perform(get("/api/interviews/" + id))
                .andExpect(jsonPath("$.designReview.phases[0].phase").value("SCOPE"))
                .andExpect(jsonPath("$.designReview.redFlags[0]").value("Skipped estimates"))
                .andExpect(jsonPath("$.questions[0].design.scale").isNotEmpty())
                .andExpect(jsonPath("$.turns[1].phase").value("HIGH_LEVEL"));

        // The next round doesn't repeat it, and deleting the interview deletes the attempt.
        String first = i.getPlan().getFirst().getDesign().slug();
        Interview next = start(RoundRequest.NONE);
        assertThat(next.getPlan().getFirst().getDesign().slug()).isNotEqualTo(first);
        mvc.perform(get("/api/design-problems").param("candidateId", String.valueOf(alex().getId())))
                .andExpect(jsonPath("$[?(@.slug == '" + first + "')].lastAttempt.score").value(7));
        service.delete(id);
        assertThat(designs.attemptsOf(alex().getId())).isEmpty();
    }

    @Test
    void focusTopicsPickMatchingProblems()
    {
        Interview started = start(new RoundRequest(null, null, List.of("Caching")));
        assertThat(started.getPlan().getFirst().getTopic()).isEqualTo("Caching");
        assertThat(started.getPlan().getFirst().getDesign().topics()).contains("Caching");
    }

    @Test
    void reattemptsAskTheSameProblem()
    {
        Interview started = start(RoundRequest.NONE);
        service.end(started.getId());
        Interview again = service.reattempt(started.getId());
        assertThat(again.getPlan().getFirst().getDesign().slug())
                .isEqualTo(started.getPlan().getFirst().getDesign().slug());
        assertThat(again.getTurns().getFirst().getPhase()).isEqualTo(DesignPhase.SCOPE);
    }

    @Test
    void theCandidateCanChooseTheProblemByName()
    {
        Interview named = start(RoundRequest.NONE, new FormatRequest(RoundType.SYSTEM_DESIGN, null, null,
                List.of("Url Shorter")));
        assertThat(named.mainQuestions()).isEqualTo(1);
        assertThat(named.getPlan().getFirst().getDesign().slug()).isEqualTo("url-shortener");

        // Asked for again right away: the cooldown doesn't apply to a problem the candidate chose.
        Interview again = start(RoundRequest.NONE, new FormatRequest(RoundType.SYSTEM_DESIGN, null, null,
                List.of("tinyurl")));
        assertThat(again.getPlan().getFirst().getDesign().slug()).isEqualTo("url-shortener");

        // A description naming a system doesn't choose it: only the problem field does.
        Interview described = start(new RoundRequest(null, "Practise designing a rate limiter.", List.of()));
        assertThat(described.getPlan()).hasSize(1);
    }

    @Test
    void unknownOrMisplacedProblemsAreReported()
    {
        assertThat(problemsError(RoundRequest.NONE, RoundType.SYSTEM_DESIGN, List.of("a quantum teleporter")))
                .contains("no system design problem called \"a quantum teleporter\"").contains("Closest:");
        assertThat(problemsError(RoundRequest.NONE, RoundType.SYSTEM_DESIGN, List.of("URL shortener", "WhatsApp")))
                .contains("one problem");
        assertThat(problemsError(new RoundRequest(null, null, List.of("Caching")), RoundType.SYSTEM_DESIGN,
                List.of("URL shortener"))).contains("not both");
        assertThat(problemsError(RoundRequest.NONE, RoundType.STANDARD, List.of("URL shortener")))
                .contains("Only coding and system design rounds");
        assertThat(org.assertj.core.api.Assertions.catchThrowableOfType(
                com.mockinterviewer.common.ValidationException.class,
                () -> start(RoundRequest.NONE, new FormatRequest(RoundType.SYSTEM_DESIGN, 2, null))).getErrors())
                .as("one problem per interview").containsKey("questionCount");
    }

    private String problemsError(RoundRequest round, RoundType type, List<String> problems)
    {
        return org.assertj.core.api.Assertions.catchThrowableOfType(
                com.mockinterviewer.common.ValidationException.class,
                () -> start(round, new FormatRequest(type, null, null, problems))).getErrors().get("problems");
    }

    @Test
    void roundTypesListTheDesignPhases() throws Exception
    {
        mvc.perform(get("/api/round-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[2].type").value("SYSTEM_DESIGN"))
                .andExpect(jsonPath("$[2].defaultQuestions").value(1))
                .andExpect(jsonPath("$[2].maxQuestions").value(1))
                .andExpect(jsonPath("$[2].phases.length()").value(4))
                .andExpect(jsonPath("$[2].phases[0].budgetMinutes").value(9))
                .andExpect(jsonPath("$[0].phases").isEmpty())
                // Coding suggests only topics that narrow the problems: not the umbrella DSA topic.
                .andExpect(jsonPath("$[1].topics[?(@ == 'Graphs')]").exists())
                .andExpect(jsonPath("$[1].topics[?(@ == 'Data Structures & Algorithms')]").doesNotExist())
                .andExpect(jsonPath("$[1].topics[?(@ == 'Complexity Analysis')]").doesNotExist())
                // Only topics the design catalog covers well, not High-Level System Design or low-level design.
                .andExpect(jsonPath("$[2].topics").isNotEmpty())
                .andExpect(jsonPath("$[2].topics[?(@ == 'Caching')]").exists())
                .andExpect(jsonPath("$[2].topics[?(@ == 'High-Level System Design')]").doesNotExist())
                .andExpect(jsonPath("$[2].topics[?(@ == 'Low-Level Design')]").doesNotExist())
                .andExpect(jsonPath("$[0].topics").isEmpty());
        mvc.perform(get("/api/design-problems"))
                .andExpect(jsonPath("$.length()").value(40))
                .andExpect(jsonPath("$[0].title").value("URL Shortener"))
                .andExpect(jsonPath("$[0].scale").doesNotExist())
                .andExpect(jsonPath("$[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].prompt").isNotEmpty())
                .andExpect(jsonPath("$[0].lastAttempt").doesNotExist());
    }

    private Interview start(RoundRequest round)
    {
        return start(round, new FormatRequest(RoundType.SYSTEM_DESIGN, null, null));
    }

    private Interview start(RoundRequest round, FormatRequest format)
    {
        return service.start(new StartCommand(
                alex().getId(), "Senior Backend Engineer", null, company.getId(), InterviewMode.ONE_ON_ONE,
                round, format, null));
    }

    private void designTurn(TurnDecision decision)
    {
        when(ai.nextDesignTurn(any(), any(), anyBoolean(), anyBoolean(), any())).thenReturn(decision);
    }

    private Candidate alex()
    {
        return candidates.findAll().stream().filter(c -> c.getName().equals("Alex")).findFirst()
                .orElseGet(() -> candidates.save(new Candidate("Alex", new ResumeUpload("cv.txt", "text/plain",
                        "Alex - backend engineer, 8 years of Java".getBytes(StandardCharsets.UTF_8)),
                        "Alex - backend engineer, 8 years building large distributed systems in Java.")));
    }
}
