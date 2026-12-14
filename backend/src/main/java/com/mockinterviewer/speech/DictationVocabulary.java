package com.mockinterviewer.speech;

import com.mockinterviewer.ai.AiOutputs.SpeechTerms;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.interview.InterviewStatus;
import com.mockinterviewer.interview.InterviewTurn;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.interviewer.Interviewer;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The words likely to come up in a dictation ({@link Vocabulary}: Whisper's prompt, Azure's phrase list), most
 * important first: in an interview the question
 * being answered, the panel's names, the problem's title and the company; talking to Nikolai his name and every
 * company in the app (users ask him to start interviews at them); then the candidate's recent employers; in coding
 * and system design rounds the words of that kind of interview Whisper mishears ({@link #CODING_TERMS},
 * {@link #DESIGN_TERMS}); then the other names and terms from their resume. There is no general technical list: Whisper already knows Kafka, Redis and the like, and every word
 * in the prompt is one it may borrow for unclear audio. The resume's names are listed by the AI once per resume, in
 * the background the first time the candidate dictates; until then the prompt goes without them.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DictationVocabulary
{

    public static final String CODING_TERMS_FILE = "/speech/coding-terms.txt";
    public static final List<String> CODING_TERMS = readTerms(CODING_TERMS_FILE);
    public static final String DESIGN_TERMS_FILE = "/speech/design-terms.txt";
    public static final List<String> DESIGN_TERMS = readTerms(DESIGN_TERMS_FILE);
    public static final int MAX_RESUME_TERMS = 40;
    public static final int MAX_EMPLOYERS = 5;
    /** The in-app assistant, whom users talk to by name. */
    public static final String NIKOLAI = "Nikolai";
    public static final int MAX_TERM_CHARS = 60;
    /** After a failed listing (no AI key, an outage), wait this long before asking again. */
    public static final Duration RETRY_AFTER = Duration.ofMinutes(10);

    private final CandidateRepository candidates;
    private final InterviewRepository interviews;
    private final CompanyRepository companies;
    private final InterviewAi ai;
    private final TransactionTemplate transactions;

    private final ExecutorService background = Executors.newSingleThreadExecutor(Thread.ofVirtual()
            .name("speech-terms").factory());
    /** Candidates whose terms are being listed, or failed to be, with when that started. */
    private final Map<Long, Instant> attempts = new ConcurrentHashMap<>();

    /**
     * @param interviewId the interview being answered, if any (its candidate and pending question are used)
     * @param candidateId the candidate dictating outside an interview, if known
     * @param roundType   outside an interview, the kind of talk to expect (the dictation test asks for CODING or
     *                    SYSTEM_DESIGN by step); an interview's own round type wins
     */
    @Transactional(readOnly = true)
    public Vocabulary vocabularyFor(Long interviewId, Long candidateId, RoundType roundType)
    {
        Interview interview = interviewId == null ? null : interviews.findById(interviewId).orElse(null);
        Candidate candidate = interview != null ? interview.getCandidate()
                : candidateId == null ? null : candidates.findById(candidateId).orElse(null);
        List<List<String>> tiers = new ArrayList<>();
        String question = null;
        if (interview != null)
        {
            List<String> room = new ArrayList<>(interview.getInterviewers().stream().map(Interviewer::getName).toList());
            if (interview.getStatus() == InterviewStatus.IN_PROGRESS)
            {
                interview.currentQuestion().map(DictationVocabulary::title).ifPresent(room::add);
                question = interview.pendingTurn().map(InterviewTurn::getQuestion).orElse(null);
            }
            room.add(interview.getCompany().getName());
            tiers.add(room);
        }
        else
        {
            List<String> chat = new ArrayList<>(List.of(NIKOLAI));
            companies.findAll(Sort.by("name")).forEach(c -> chat.add(c.getName()));
            tiers.add(chat);
        }
        if (candidate != null)
        {
            if (candidate.getSpeechTerms() == null || candidate.getSpeechEmployers() == null)
            {
                listInBackground(candidate.getId());
            }
            tiers.add(candidate.speechEmployerList());
        }
        RoundType talk = interview != null ? interview.getRoundType() : roundType;
        if (talk == RoundType.CODING)
        {
            tiers.add(CODING_TERMS);
        }
        else if (talk == RoundType.SYSTEM_DESIGN)
        {
            tiers.add(DESIGN_TERMS);
        }
        if (candidate != null)
        {
            tiers.add(candidate.speechTermList());
        }
        return new Vocabulary(tiers, question);
    }

    /** Whisper's prompt for the same dictation ({@link #vocabularyFor}). */
    @Transactional(readOnly = true)
    public String promptFor(Long interviewId, Long candidateId, RoundType roundType)
    {
        return vocabularyFor(interviewId, candidateId, roundType).whisperPrompt();
    }

    private static String title(InterviewQuestion q)
    {
        return q.getProblem() != null ? q.getProblem().title() : q.getDesign() != null ? q.getDesign().title() : null;
    }

    private void listInBackground(Long candidateId)
    {
        Instant now = Instant.now();
        Instant started = attempts.compute(candidateId,
                (id, last) -> last == null || last.plus(RETRY_AFTER).isBefore(now) ? now : last);
        if (started == now) // the same object only when this call recorded it
        {
            background.execute(() -> list(candidateId));
        }
    }

    private void list(Long candidateId)
    {
        try
        {
            Candidate candidate = candidates.findById(candidateId).orElse(null);
            if (candidate == null || (candidate.getSpeechTerms() != null && candidate.getSpeechEmployers() != null))
            {
                attempts.remove(candidateId);
                return;
            }
            Instant resumeVersion = candidate.getResumeUpdatedAt();
            SpeechTerms listed = ai.listSpeechTerms(candidate.getResumeText());
            List<String> employers = clean(listed == null ? null : listed.employers(), MAX_EMPLOYERS);
            List<String> terms = clean(listed == null ? null : listed.terms(), MAX_RESUME_TERMS);
            transactions.executeWithoutResult(status -> candidates.findById(candidateId)
                    // A resume replaced meanwhile gets its own list.
                    .filter(fresh -> Objects.equals(fresh.getResumeUpdatedAt(), resumeVersion))
                    .ifPresent(fresh -> fresh.listSpeechTerms(employers, terms)));
            attempts.remove(candidateId);
            log.info("Candidate {}: {} employers and {} resume terms listed for dictation", candidateId,
                    employers.size(), terms.size());
        }
        catch (RuntimeException e)
        {
            log.warn("Candidate {}: could not list resume terms for dictation; retrying in {} min: {}", candidateId,
                    RETRY_AFTER.toMinutes(), e.toString());
        }
    }

    /** Each term once, on one line, not too long, at most {@code max}. */
    static List<String> clean(List<String> terms, int max)
    {
        if (terms == null)
        {
            return List.of();
        }
        return terms.stream()
                .filter(Objects::nonNull)
                .map(t -> t.strip().replaceAll("\\s+", " "))
                .filter(t -> !t.isEmpty() && t.length() <= MAX_TERM_CHARS)
                .distinct()
                .limit(max)
                .toList();
    }

    private static List<String> readTerms(String file)
    {
        try (InputStream in = DictationVocabulary.class.getResourceAsStream(file))
        {
            if (in == null)
            {
                throw new IllegalStateException(file + " is missing");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                    .toList();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    @PreDestroy
    void stop()
    {
        background.shutdownNow();
    }
}
