package com.mockinterviewer.candidate;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.List;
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
    /**
     * Names and terms from the resume that Whisper would mishear, one per line ({@code speech/DictationVocabulary});
     * null until listed, which happens the first time the candidate dictates after each resume upload.
     */
    @Column(columnDefinition = "TEXT")
    private String speechTerms;
    /** The companies the resume says they worked at, most recent first, one per line; null until listed, as above. */
    @Column(columnDefinition = "TEXT")
    private String speechEmployers;
    /** Their voice ({@code speech/VoiceProfile}), from the sentences they chose to read; null = not enrolled. */
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(length = 4096)
    private byte[] voiceProfile;
    /** The speaker model that made it: another model's profiles mean nothing to it. */
    private String voiceProfileModel;
    private Instant voiceEnrolledAt;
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
        this.speechTerms = null;
        this.speechEmployers = null;
        this.resumeUpdatedAt = Instant.now();
    }

    /** @return the resume's terms for Whisper; empty when listed and there are none, or not listed yet */
    public List<String> speechTermList()
    {
        return speechTerms == null || speechTerms.isBlank() ? List.of() : List.of(speechTerms.split("\n"));
    }

    /** @return the companies they worked at, most recent first; empty when none or not listed yet */
    public List<String> speechEmployerList()
    {
        return speechEmployers == null || speechEmployers.isBlank() ? List.of() : List.of(speechEmployers.split("\n"));
    }

    public void listSpeechTerms(List<String> employers, List<String> terms)
    {
        this.speechEmployers = String.join("\n", employers);
        this.speechTerms = String.join("\n", terms);
    }

    public void enrolVoice(byte[] profile, String model)
    {
        this.voiceProfile = profile;
        this.voiceProfileModel = model;
        this.voiceEnrolledAt = Instant.now();
    }

    public void removeVoice()
    {
        this.voiceProfile = null;
        this.voiceProfileModel = null;
        this.voiceEnrolledAt = null;
    }

    public ResumeUpload resume()
    {
        return new ResumeUpload(resumeFileName, resumeContentType, resumeData);
    }
}
