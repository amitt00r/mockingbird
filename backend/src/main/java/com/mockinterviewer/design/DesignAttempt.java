package com.mockinterviewer.design;

import com.mockinterviewer.problem.AttemptStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One candidate's go at one catalog design problem in one interview, written when the interview ends, so new
 * rounds avoid problems the candidate did well on recently or saw in the last week. Interviews are referenced by
 * id (no foreign key): deleting an interview deletes its attempts explicitly.
 */
@Entity
@Table(indexes = {@Index(columnList = "candidateKey"), @Index(columnList = "interviewId")})
public class DesignAttempt
{

    /** A design counts as done well at this overall score (0-10). */
    public static final int WELL_DONE_SCORE = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 80)
    private String slug;
    @Column(nullable = false)
    private Long interviewId;

    /** The candidate's name, normalised ({@code ProblemService.candidateKey}). */
    @Column(nullable = false, length = 120)
    private String candidateKey;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AttemptStatus status;

    /** Overall 0-10 for the whole problem; 0 when skipped, null when not reached or not scored. */
    private Integer score;
    @Column(nullable = false)
    private Instant attemptedAt;

    protected DesignAttempt()
    {
    }

    DesignAttempt(String slug, Long interviewId, String candidateKey, AttemptStatus status, Integer score,
            Instant attemptedAt)
    {
        this.slug = slug;
        this.interviewId = interviewId;
        this.candidateKey = candidateKey;
        this.status = status;
        this.score = score;
        this.attemptedAt = attemptedAt;
    }

    public boolean doneWell()
    {
        return status == AttemptStatus.ANSWERED && score != null && score >= WELL_DONE_SCORE;
    }

    public String getSlug() { return slug; }

    public Long getInterviewId() { return interviewId; }

    public AttemptStatus getStatus() { return status; }

    public Integer getScore() { return score; }

    public Instant getAttemptedAt() { return attemptedAt; }
}
