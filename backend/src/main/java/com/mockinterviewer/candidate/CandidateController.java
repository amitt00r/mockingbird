package com.mockinterviewer.candidate;

import com.mockinterviewer.candidate.CandidateDtos.CandidateResponse;
import com.mockinterviewer.candidate.CandidateDtos.ResumeTextResponse;
import com.mockinterviewer.interview.InterviewService;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Enrolling candidates (name + resume, read by the AI once), updating them, and deleting them with their interviews. */
@RestController
@RequestMapping("/api/candidates")
@RequiredArgsConstructor
public class CandidateController
{

    private final CandidateService candidates;
    private final InterviewService interviews;

    @GetMapping
    public List<CandidateResponse> list()
    {
        Map<Long, Long> counts = interviews.interviewCounts();
        return candidates.list().stream().map(c -> CandidateResponse.from(c, counts.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    /** Multipart: {@code name} and the {@code resume} file; the AI reads the resume, so this can take a while. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public CandidateResponse create(@RequestParam(required = false) String name,
            @RequestPart(required = false) MultipartFile resume) throws IOException
    {
        return CandidateResponse.from(candidates.create(name, upload(resume)), 0);
    }

    /** Multipart: a new {@code name} and/or a new {@code resume} file (read by the AI again); missing parts stay. */
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CandidateResponse update(@PathVariable Long id, @RequestParam(required = false) String name,
            @RequestPart(required = false) MultipartFile resume) throws IOException
    {
        Candidate updated = candidates.update(id, name, upload(resume));
        return CandidateResponse.from(updated, interviews.interviewCounts().getOrDefault(id, 0L));
    }

    @GetMapping("/{id}/resume/text")
    public ResumeTextResponse resumeText(@PathVariable Long id)
    {
        return new ResumeTextResponse(candidates.get(id).getResumeText());
    }

    /** The resume file as uploaded. */
    @GetMapping("/{id}/resume")
    public ResponseEntity<byte[]> resume(@PathVariable Long id)
    {
        ResumeUpload file = candidates.resume(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType() == null ? ResumeFiles.TEXT : file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.fileName() == null ? "resume" : file.fileName()).build().toString())
                .body(file.data());
    }

    /** Deletes the candidate and every interview they took; companies, interviewers and catalogs stay. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id)
    {
        interviews.deleteCandidate(id);
    }

    private static ResumeUpload upload(MultipartFile file) throws IOException
    {
        return file == null || file.isEmpty() ? null
                : new ResumeUpload(file.getOriginalFilename(), file.getContentType(), file.getBytes());
    }
}
