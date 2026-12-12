package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mockinterviewer.ai.AiOutputs.SpeechTerms;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.candidate.ResumeUpload;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.interview.InterviewService;
import com.mockinterviewer.interview.InterviewService.StartCommand;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.interviewer.InterviewerRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Whisper's prompt: the names likely to come up, with the resume's listed by the AI once, in the background. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:vocabularytest;DB_CLOSE_DELAY=-1",
        "app.ai.max-questions=2"
})
@RequiredArgsConstructor
class DictationVocabularyTest
{

    private final DictationVocabulary vocabulary;
    private final CandidateRepository candidates;
    private final CompanyRepository companies;
    private final InterviewerRepository interviewers;
    private final InterviewRepository interviews;
    private final InterviewService interviewService;

    @MockitoBean InterviewAi ai;

    @BeforeEach
    void setUp()
    {
        interviews.deleteAll();
        candidates.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        companies.save(new Company("Initech", "Tech", "", "", null));
        companies.save(new Company("Globex", "Tech", "", "", null));
    }

    @Test
    void inAnInterviewTellsTheQuestionThePanelAndTheCompanyNotNikolai()
    {
        Company acme = companies.save(new Company("Acme", "Tech", "", "", null));
        interviewers.save(new Interviewer("Priyanka Raghunathan", "Staff Engineer", 12, "Java", "", null, acme));
        Long candidateId = candidates.save(new Candidate("Alex", resume(), "Resume.")).getId();
        when(ai.listSpeechTerms(any())).thenReturn(new SpeechTerms(List.of(), List.of()));
        when(ai.planInterview(any(), any())).thenReturn(List.of(new PlannedQuestion("Caching", "Where would you put a cache?"),
                new PlannedQuestion("Queues", "Kafka or SQS?")));
        Interview interview = interviewService.start(new StartCommand(candidateId, null, null, acme.getId(),
                InterviewMode.ONE_ON_ONE, null, null, null));

        String prompt = vocabulary.promptFor(interview.getId(), null, RoundType.CODING);

        // Not a coding round, so no coding words, whatever the request says.
        assertThat(prompt).contains("Acme, Priyanka Raghunathan.").doesNotContain("Nikolai", "Initech", "Dijkstra");
        assertThat(prompt).endsWith(interview.pendingTurn().orElseThrow().getQuestion().strip().replaceAll("\\s+", " "));
    }

    @Test
    void listsTheResumesTermsOnceAndThenTellsWhisperThem()
    {
        when(ai.listSpeechTerms(any())).thenReturn(new SpeechTerms(List.of("Acme Pay", "Quorvex"),
                List.of(" Ledgerly ", "Tessellate", "Ledgerly", "")));
        Long id = candidates.save(new Candidate("Alex", resume(), "Built Ledgerly at Acme Pay.")).getId();

        assertThat(vocabulary.promptFor(null, id, null)).isEqualTo("Initech, Globex, Nikolai.");

        await().atMost(Duration.ofSeconds(5)).until(() -> candidates.findById(id).orElseThrow().getSpeechTerms() != null);
        Candidate listed = candidates.findById(id).orElseThrow();
        assertThat(listed.speechEmployerList()).containsExactly("Acme Pay", "Quorvex");
        assertThat(listed.speechTermList()).containsExactly("Ledgerly", "Tessellate");
        // Least important first: resume terms, then employers, then Nikolai and the app's companies, nearest the end.
        assertThat(vocabulary.promptFor(null, id, null))
                .isEqualTo("Tessellate, Ledgerly, Quorvex, Acme Pay, Initech, Globex, Nikolai.");
        // Coding talk: the coding words come between the employers and the other resume terms.
        assertThat(vocabulary.promptFor(null, id, RoundType.CODING))
                .startsWith("Tessellate, Ledgerly, ")
                .contains("Kahn's algorithm", "Dijkstra")
                .endsWith("Big O, Quorvex, Acme Pay, Initech, Globex, Nikolai.");
        verify(ai, times(1)).listSpeechTerms("Built Ledgerly at Acme Pay.");
    }

    @Test
    void replacingTheResumeListsItsTermsAgain()
    {
        Candidate candidate = new Candidate("Alex", resume(), "Old resume.");
        candidate.listSpeechTerms(List.of("OldCo"), List.of("OldProject"));
        candidate.replaceResume(resume(), "New resume.");
        assertThat(candidate.getSpeechTerms()).isNull();
        assertThat(candidate.getSpeechEmployers()).isNull();
        assertThat(candidate.speechEmployerList()).isEmpty();
        assertThat(candidate.speechTermList()).isEmpty();
    }

    @Test
    void worksWithoutACandidate()
    {
        assertThat(vocabulary.promptFor(null, null, null)).isEqualTo("Initech, Globex, Nikolai.");
        assertThat(vocabulary.promptFor(12345L, 6789L, null)).isEqualTo("Initech, Globex, Nikolai.");
        assertThat(vocabulary.promptFor(null, null, RoundType.CODING))
                .contains("O(n log n)", "Dijkstra", "memoization", "deque").endsWith("Big O, Initech, Globex, Nikolai.")
                .hasSizeLessThanOrEqualTo(WhisperPrompt.MAX_CHARS);
        assertThat(vocabulary.promptFor(null, null, RoundType.SYSTEM_DESIGN))
                .contains("geohash", "fan-out on write", "consistent hashing").doesNotContain("Dijkstra")
                .endsWith("idempotent, Initech, Globex, Nikolai.")
                .hasSizeLessThanOrEqualTo(WhisperPrompt.MAX_CHARS);
        assertThat(vocabulary.promptFor(null, null, RoundType.STANDARD)).isEqualTo("Initech, Globex, Nikolai.");
    }

    private static ResumeUpload resume()
    {
        return new ResumeUpload("cv.txt", "text/plain", "cv".getBytes(StandardCharsets.UTF_8));
    }
}
