package com.mockinterviewer.candidate;

import com.mockinterviewer.ai.AiOutputs.ResumeTranscript;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.common.ConflictException;
import com.mockinterviewer.common.NotFoundException;
import com.mockinterviewer.common.ValidationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The enrolled candidates. A resume is read into text by the AI once, when it is uploaded (adding a candidate or
 * replacing their resume), so interviews never process the file again. Deleting a candidate with their interviews
 * is {@code InterviewService.deleteCandidate}, which owns the interviews.
 */
@Service
@Transactional
@Slf4j
@RequiredArgsConstructor
public class CandidateService
{

    public static final int MAX_CANDIDATES = 3;
    public static final int MAX_NAME_CHARS = 100;

    private final CandidateRepository candidates;
    private final InterviewAi ai;

    @Transactional(readOnly = true)
    public List<Candidate> list()
    {
        return candidates.findAllByOrderByCreatedAtAsc();
    }

    @Transactional(readOnly = true)
    public Candidate get(Long id)
    {
        return find(id).orElseThrow(() -> new NotFoundException("Candidate", id));
    }

    @Transactional(readOnly = true)
    public Optional<Candidate> find(Long id)
    {
        return id == null ? Optional.empty() : candidates.findById(id);
    }

    /** The resume file as uploaded, for downloading it again. */
    @Transactional(readOnly = true)
    public ResumeUpload resume(Long id)
    {
        return get(id).resume();
    }

    /** Enrols a candidate; the AI reads the resume first, so nothing is saved if that fails. */
    public Candidate create(String name, ResumeUpload resume)
    {
        if (candidates.count() >= MAX_CANDIDATES)
        {
            throw new ConflictException("At most " + MAX_CANDIDATES + " candidates can be enrolled. Delete one to "
                    + "add another.");
        }
        Map<String, String> errors = new LinkedHashMap<>();
        String cleanName = checkName(name, null, errors);
        String contentType = ResumeFiles.check(resume, errors);
        if (!errors.isEmpty())
        {
            throw new ValidationException(errors);
        }
        ResumeUpload upload = new ResumeUpload(resume.fileName(), contentType, resume.data());
        Candidate saved = candidates.save(new Candidate(cleanName, upload, read(upload)));
        log.info("Candidate {} enrolled ({} resume, {} characters of text)", saved.getId(), contentType,
                saved.getResumeText().length());
        return saved;
    }

    /** Renames a candidate and/or replaces their resume (read by the AI again); null leaves a part as it is. */
    public Candidate update(Long id, String name, ResumeUpload resume)
    {
        Candidate candidate = get(id);
        Map<String, String> errors = new LinkedHashMap<>();
        String cleanName = name == null ? null : checkName(name, id, errors);
        String contentType = resume == null ? null : ResumeFiles.check(resume, errors);
        if (!errors.isEmpty())
        {
            throw new ValidationException(errors);
        }
        if (cleanName != null)
        {
            candidate.rename(cleanName);
        }
        if (resume != null)
        {
            ResumeUpload upload = new ResumeUpload(resume.fileName(), contentType, resume.data());
            candidate.replaceResume(upload, read(upload));
            log.info("Candidate {}: resume replaced ({} characters of text)", id, candidate.getResumeText().length());
        }
        return candidate;
    }

    /**
     * Enrols a candidate from a resume stored before candidates existed, with text read locally (no AI call at
     * startup). Ignores the limit: the caller decides how many to create.
     */
    public Candidate adopt(String name, ResumeUpload resume)
    {
        String text = ResumeFiles.localText(resume);
        return candidates.save(new Candidate(name, resume, text));
    }

    /** Only for {@code InterviewService.deleteCandidate}, after it has deleted the candidate's interviews. */
    public void delete(Candidate candidate)
    {
        candidates.delete(candidate);
        log.info("Candidate {} deleted", candidate.getId());
    }

    private String read(ResumeUpload resume)
    {
        ResumeTranscript transcript = ai.readResume(resume.fileName(), resume.data(),
                ResumeFiles.PDF.equals(resume.contentType()));
        if (transcript == null)
        {
            throw new AiResponseException("The AI couldn't read the resume. Please try again.");
        }
        if (!transcript.resume())
        {
            throw new ValidationException(Map.of("resume", "That doesn't look like a resume. Upload your resume or CV."));
        }
        String text = transcript.text() == null ? "" : transcript.text().strip();
        if (text.replaceAll("\\s", "").length() < ResumeFiles.MIN_RESUME_TEXT_CHARS)
        {
            throw new ValidationException(Map.of("resume", "No text could be read from that resume. Upload a clearer "
                    + "copy, or a text file."));
        }
        return text;
    }

    private String checkName(String name, Long id, Map<String, String> errors)
    {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty())
        {
            errors.put("name", "Enter the candidate's name.");
        }
        else if (clean.length() > MAX_NAME_CHARS)
        {
            errors.put("name", "Name must be " + MAX_NAME_CHARS + " characters or fewer.");
        }
        else if (id == null ? candidates.existsByNameIgnoreCase(clean) : candidates.existsByNameIgnoreCaseAndIdNot(clean, id))
        {
            errors.put("name", "There is already a candidate called " + clean + ".");
        }
        return clean;
    }
}
