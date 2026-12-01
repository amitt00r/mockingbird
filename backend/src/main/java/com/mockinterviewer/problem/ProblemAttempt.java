package com.mockinterviewer.problem;

import com.mockinterviewer.interview.CodeLanguage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One candidate's go at one catalog problem in one interview (originals and reattempts alike), written when the
 * interview ends. Selection reads these to keep problems the candidate solved well, or saw in the last week, out
 * of new rounds. Interviews are referenced by id (no foreign key): deleting an interview deletes its attempts
 * explicitly.
 */
@Entity
@Table(indexes = {@Index(columnList = "candidateKey"), @Index(columnList = "interviewId")})
public class ProblemAttempt
{

    /** A problem counts as solved well at this overall score (0-10), or when every test passed. */
    public static final int WELL_SOLVED_SCORE = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Problem problem;
    @Column(nullable = false)
    private Long interviewId;
    @Column(nullable = false)
    private Long questionId;

    /** The candidate's name, normalised ({@link ProblemService#candidateKey}). */
    @Column(nullable = false, length = 120)
    private String candidateKey;
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private CodeLanguage language;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AttemptStatus status;

    /** Overall 0-10 for the whole discussion; 0 when skipped, null when not reached or not scored. */
    private Integer score;

    /** From the last code submitted for the problem; null when none was. */
    private Integer testsPassed;
    private Integer testsTotal;
    private int followUps;

    /** Time spent answering the problem and its follow-ups, as measured in the room; null when unknown. */
    private Integer responseSeconds;
    @Column(nullable = false)
    private Instant attemptedAt;

    protected ProblemAttempt()
    {
    }

    public ProblemAttempt(Problem problem, Long interviewId, Long questionId, String candidateKey,
            CodeLanguage language, AttemptStatus status, Integer score, Integer testsPassed, Integer testsTotal,
            int followUps, Integer responseSeconds, Instant attemptedAt)
    {
        this.problem = problem;
        this.interviewId = interviewId;
        this.questionId = questionId;
        this.candidateKey = candidateKey;
        this.language = language;
        this.status = status;
        this.score = score;
        this.testsPassed = testsPassed;
        this.testsTotal = testsTotal;
        this.followUps = followUps;
        this.responseSeconds = responseSeconds;
        this.attemptedAt = attemptedAt;
    }

    /** Scored at least {@link #WELL_SOLVED_SCORE}, or passed every test. */
    public boolean solvedWell()
    {
        return (score != null && score >= WELL_SOLVED_SCORE)
                || (testsTotal != null && testsTotal > 0 && testsTotal.equals(testsPassed));
    }

    public Long getId() { return id; }

    public Problem getProblem() { return problem; }

    public Long getInterviewId() { return interviewId; }

    public Long getQuestionId() { return questionId; }

    public String getCandidateKey() { return candidateKey; }

    public CodeLanguage getLanguage() { return language; }

    public AttemptStatus getStatus() { return status; }

    public Integer getScore() { return score; }

    public Integer getTestsPassed() { return testsPassed; }

    public Integer getTestsTotal() { return testsTotal; }

    public int getFollowUps() { return followUps; }

    public Integer getResponseSeconds() { return responseSeconds; }

    public Instant getAttemptedAt() { return attemptedAt; }
}
