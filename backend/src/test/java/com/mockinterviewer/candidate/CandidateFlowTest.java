package com.mockinterviewer.candidate;

import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.AiOutputs.ResumeTranscript;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.design.DesignAttemptRepository;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.interview.InterviewService;
import com.mockinterviewer.interview.InterviewService.StartCommand;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerRepository;
import com.mockinterviewer.problem.AttemptStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Enrolling candidates, reading resumes once, interviews owned by candidates, deleting them, and the backfill. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:candidatetest;DB_CLOSE_DELAY=-1",
        "app.ai.max-questions=2"
})
@AutoConfigureMockMvc
@RequiredArgsConstructor
class CandidateFlowTest
{

    private static final String RESUME = "Alex Doe - backend engineer, 6 years of Java, Spring and Kafka at a bank.";

    private final MockMvc mvc;
    private final CandidateService candidates;
    private final CandidateRepository candidateRows;
    private final InterviewService interviews;
    private final InterviewRepository interviewRows;
    private final CompanyRepository companies;
    private final InterviewerRepository interviewers;
    private final DesignService designs;
    private final DesignAttemptRepository designAttempts;

    private Company company;

    @MockitoBean InterviewAi ai;

    @BeforeEach
    void setUp()
    {
        interviewRows.deleteAll();
        designAttempts.deleteAll();
        candidateRows.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        company = companies.save(new Company("Acme", "Tech", "", "", null));
        interviewers.save(new Interviewer("Priya", "Staff Engineer", 12, "Java", "", null, company));
        // The AI transcribes what it is given, tidied.
        when(ai.readResume(any(), any(), anyBoolean())).thenAnswer(inv -> new ResumeTranscript(true,
                "READ: " + new String((byte[]) inv.getArgument(1), StandardCharsets.UTF_8)));
        when(ai.planInterview(any(), any())).thenReturn(List.of(new PlannedQuestion("Caching", "Design a cache?"),
                new PlannedQuestion("Queues", "Kafka or SQS?")));
    }

    @Test
    void enrollingReadsTheResumeOnceAndAllowsAtMostThree() throws Exception
    {
        mvc.perform(multipart("/api/candidates").file(file(RESUME)).param("name", "  Alex   Doe "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Alex Doe"))
                .andExpect(jsonPath("$.resumeFileName").value("cv.txt"))
                .andExpect(jsonPath("$.interviewCount").value(0));
        verify(ai, times(1)).readResume(eq("cv.txt"), any(), eq(false));
        Long id = candidates.list().getFirst().getId();
        mvc.perform(get("/api/candidates/" + id + "/resume/text")).andExpect(jsonPath("$.text").value("READ: " + RESUME));
        mvc.perform(get("/api/candidates/" + id + "/resume")).andExpect(status().isOk());

        // Every field problem at once; a duplicate name (case ignored) is one.
        mvc.perform(multipart("/api/candidates").param("name", "alex doe"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value(containsString("already")))
                .andExpect(jsonPath("$.errors.resume").exists());

        // Not a resume: nothing is saved.
        doReturn(new ResumeTranscript(false, "")).when(ai).readResume(eq("letter.txt"), any(), anyBoolean());
        mvc.perform(multipart("/api/candidates").file(new MockMultipartFile("resume", "letter.txt", "text/plain",
                        "Dear hiring manager, I am writing to apply for the role you advertised last week.".getBytes()))
                        .param("name", "Sam"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.resume").value(containsString("doesn't look like a resume")));
        assertThat(candidates.list()).hasSize(1);

        candidates.create("Sam", upload(RESUME.replace("Alex Doe", "Sam")));
        candidates.create("Kim", upload(RESUME.replace("Alex Doe", "Kim")));
        mvc.perform(multipart("/api/candidates").file(file(RESUME)).param("name", "Lee"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("At most 3")));
        mvc.perform(get("/api/candidates")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void interviewsUseTheResumeTextTheyStartedWithAndListsFilterByCandidate() throws Exception
    {
        Candidate alex = candidates.create("Alex", upload(RESUME));
        Candidate sam = candidates.create("Sam", upload(RESUME.replace("Alex Doe", "Sam")));
        Interview first = start(alex);
        assertThat(first.getResumeText()).isEqualTo("READ: " + RESUME);
        assertThat(first.getCandidateName()).isEqualTo("Alex");
        start(sam);

        // A new resume is read again; later interviews get it, earlier ones and their reattempts keep theirs.
        mvc.perform(multipart("/api/candidates/" + alex.getId()).file(file(RESUME + " Now a staff engineer."))
                        .param("name", "Alex Doe").with(r ->
                        {
                            r.setMethod("PUT");
                            return r;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alex Doe"))
                .andExpect(jsonPath("$.interviewCount").value(1));
        assertThat(start(alex).getResumeText()).endsWith("Now a staff engineer.");
        interviews.end(first.getId());
        assertThat(interviews.reattempt(first.getId()).getResumeText()).isEqualTo("READ: " + RESUME);
        verify(ai, times(3)).readResume(any(), any(), anyBoolean());

        mvc.perform(get("/api/interviews").param("status", "IN_PROGRESS,COMPLETED,ABANDONED")
                        .param("candidateId", String.valueOf(alex.getId())))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].candidateName").value("Alex Doe"))
                .andExpect(jsonPath("$[0].candidateId").value(alex.getId()));
        mvc.perform(get("/api/interviews").param("status", "IN_PROGRESS")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void deletingACandidateDeletesTheirInterviewsAndAttemptsOnly() throws Exception
    {
        Candidate alex = candidates.create("Alex", upload(RESUME));
        Candidate sam = candidates.create("Sam", upload(RESUME.replace("Alex Doe", "Sam")));
        Interview original = start(alex);
        interviews.end(original.getId());
        Interview retake = interviews.reattempt(original.getId());
        designs.recordAttempts(original.getId(), Instant.now(),
                List.of(new DesignService.AttemptRecord("url-shortener", alex.getId(), AttemptStatus.ANSWERED, 7)));
        Interview samsInterview = start(sam);

        mvc.perform(delete("/api/candidates/" + alex.getId())).andExpect(status().isNoContent());

        assertThat(interviewRows.findById(original.getId())).isEmpty();
        assertThat(interviewRows.findById(retake.getId())).isEmpty();
        assertThat(designs.attemptsOf(alex.getId())).isEmpty();
        assertThat(interviewRows.findById(samsInterview.getId())).isPresent();
        assertThat(candidates.list()).extracting(Candidate::getName).containsExactly("Sam");
        assertThat(companies.count()).isEqualTo(1);
        assertThat(interviewers.count()).isEqualTo(1);
    }

    @Test
    void startNeedsAnEnrolledCandidate()
    {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> interviews.start(new StartCommand(424242L, null,
                        null, company.getId(), InterviewMode.ONE_ON_ONE, null, null, null)))
                .isInstanceOfSatisfying(com.mockinterviewer.common.ValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("candidateId"));
        verify(ai, never()).planInterview(any(), any());
    }

    @Test
    void interviewsFromBeforeCandidatesGetOneCandidatePerNameUpToTheLimit() throws Exception
    {
        // Newest first: "alex  doe" twice (any case and spacing), then Sam, Kim, and Lee, the oldest, over the limit.
        Interview lee = legacy("Lee");
        Interview kim = legacy("Kim");
        Interview sam = legacy("Sam");
        Interview alexOld = legacy("alex  doe");
        Interview alexNew = legacy("Alex Doe");
        designs.recordAttempts(alexOld.getId(), Instant.now(),
                List.of(new DesignService.AttemptRecord("url-shortener", null, AttemptStatus.ANSWERED, 8)));

        interviews.backfillCandidates();

        assertThat(candidates.list()).extracting(Candidate::getName)
                .containsExactlyInAnyOrder("Alex Doe", "Sam", "Kim");
        Candidate alex = candidates.list().stream().filter(c -> c.getName().equals("Alex Doe")).findFirst().orElseThrow();
        assertThat(alex.getResumeText()).as("read locally, from the newest interview").contains("Alex Doe");
        assertThat(interviewRows.findById(alexOld.getId()).orElseThrow().getCandidateId()).isEqualTo(alex.getId());
        assertThat(interviewRows.findById(alexNew.getId()).orElseThrow().getCandidateId()).isEqualTo(alex.getId());
        assertThat(interviewRows.findById(sam.getId()).orElseThrow().getCandidateId()).isNotNull();
        assertThat(interviewRows.findById(kim.getId()).orElseThrow().getCandidateId()).isNotNull();
        assertThat(interviewRows.findById(lee.getId())).as("over the limit").isEmpty();
        assertThat(designs.attemptsOf(alex.getId())).singleElement()
                .satisfies(a -> assertThat(a.getInterviewId()).isEqualTo(alexOld.getId()));
        verify(ai, never()).readResume(any(), any(), anyBoolean());

        // Nothing left to link: a second run changes nothing.
        interviews.backfillCandidates();
        assertThat(candidates.list()).hasSize(3);
    }

    private Interview start(Candidate candidate)
    {
        return interviews.start(new StartCommand(candidate.getId(), null, null, company.getId(),
                InterviewMode.ONE_ON_ONE, null, null, null));
    }

    /**
     * An interview as stored before candidates: a typed name and its own resume. Started now, so callers create
     * them oldest first; the pause keeps their start times apart.
     */
    private Interview legacy(String name) throws InterruptedException
    {
        Thread.sleep(2);
        return interviewRows.save(new Interview(name, null, null, company, InterviewMode.ONE_ON_ONE, List.of(),
                "cv.txt", "text/plain", (name + " - backend engineer, 6 years of Java and Kafka.")
                        .getBytes(StandardCharsets.UTF_8)));
    }

    private static MockMultipartFile file(String text)
    {
        return new MockMultipartFile("resume", "cv.txt", "text/plain", text.getBytes(StandardCharsets.UTF_8));
    }

    private static ResumeUpload upload(String text)
    {
        return new ResumeUpload("cv.txt", "text/plain", text.getBytes(StandardCharsets.UTF_8));
    }
}
