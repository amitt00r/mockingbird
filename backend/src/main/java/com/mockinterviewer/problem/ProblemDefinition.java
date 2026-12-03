package com.mockinterviewer.problem;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.interview.CodingProblemConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

/**
 * A catalog problem as written up, in our own words (never copied from a problem site): statement, examples,
 * constraints, signature, tests and a reference solution. {@link CodingProblem#language()} is the reference
 * solution's language; the candidate may code in either language. Keyed by the problem's id.
 */
@Entity
public class ProblemDefinition
{

    @Id
    private Long problemId;
    @Convert(converter = CodingProblemConverter.class)
    @Column(nullable = false, columnDefinition = "TEXT")
    private CodingProblem definition;

    /** The reference solution ran and agreed with every visible example. Unverified ones are checked again on use. */
    private boolean verified;
    @Column(nullable = false)
    private Instant writtenAt;
    /**
     * SHA-256 of the bundled file ({@code problems/definitions/<slug>.json}) this write-up was stored from; null when
     * the AI wrote it or it was stored before files were tracked. Startup re-syncs the write-up when the file differs.
     */
    @Column(length = 64)
    private String bundledHash;

    protected ProblemDefinition()
    {
    }

    ProblemDefinition(Long problemId, CodingProblem definition, boolean verified)
    {
        this.problemId = problemId;
        this.definition = definition;
        this.verified = verified;
        this.writtenAt = Instant.now();
    }

    /** A write-up stored from a bundled file, unverified until its first use. */
    static ProblemDefinition bundled(Long problemId, CodingProblem definition, String hash)
    {
        ProblemDefinition d = new ProblemDefinition(problemId, definition, false);
        d.bundledHash = hash;
        return d;
    }

    /** Replaces the write-up with a bundled file's (changed or not stored from it before); checked again on use. */
    void resync(CodingProblem fromFile, String hash)
    {
        this.definition = fromFile;
        this.verified = false;
        this.writtenAt = Instant.now();
        this.bundledHash = hash;
    }

    void markVerified(CodingProblem checked)
    {
        this.definition = checked;
        this.verified = true;
    }

    public Long getProblemId() { return problemId; }

    public CodingProblem getDefinition() { return definition; }

    public boolean isVerified() { return verified; }

    public Instant getWrittenAt() { return writtenAt; }

    public String getBundledHash() { return bundledHash; }
}
