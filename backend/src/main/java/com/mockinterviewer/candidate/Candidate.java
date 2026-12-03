package com.mockinterviewer.candidate;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A person enrolled to practise ({@link CandidateService#MAX_CANDIDATES} at most). Owns all transactional data:
 * every interview belongs to one candidate, and deleting the candidate deletes their interviews. The resume is read
 * by the AI once, when it is uploaded; interviews copy {@link #resumeText} when they start.
 */
@Entity
@Getter
public class Candidate
{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = CandidateService.MAX_NAME_CHARS)
    private String name;
    private String resumeFileName;
    private String resumeContentType;

    /** The uploaded file, kept so it can be downloaded again. */
    @Basic(fetch = FetchType.LAZY)
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(length = 10 * 1024 * 1024)
    private byte[] resumeData;

    /** The resume as plain text, transcribed by the AI from the file; what interviews are given. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String resumeText;
    private Instant createdAt = Instant.now();
    private Instant resumeUpdatedAt = Instant.now();

    protected Candidate()
    {
    }

    public Candidate(String name, ResumeUpload resume, String resumeText)
    {
        this.name = name;
        replaceResume(resume, resumeText);
    }

    public void rename(String name)
    {
        this.name = name;
    }

    public void replaceResume(ResumeUpload resume, String resumeText)
    {
        this.resumeFileName = resume.fileName();
        this.resumeContentType = resume.contentType();
        this.resumeData = resume.data();
        this.resumeText = resumeText;
        this.resumeUpdatedAt = Instant.now();
    }

    public ResumeUpload resume()
    {
        return new ResumeUpload(resumeFileName, resumeContentType, resumeData);
    }
}
