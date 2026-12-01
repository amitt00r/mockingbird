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

    void markVerified(CodingProblem checked)
    {
        this.definition = checked;
        this.verified = true;
    }

    public Long getProblemId() { return problemId; }

    public CodingProblem getDefinition() { return definition; }

    public boolean isVerified() { return verified; }

    public Instant getWrittenAt() { return writtenAt; }
}
