package com.mockinterviewer.interview;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Code the candidate wrote in the room's code editor and submitted with an answer. */
@Embeddable
public class TurnCode
{

    public static final int MAX_SOURCE_CHARS = 50_000;

    @Enumerated(EnumType.STRING)
    @Column(name = "code_language", length = 16)
    private CodeLanguage language;
    @Column(name = "code_source", columnDefinition = "TEXT")
    private String source;

    /** Tests passed and run when the code was submitted for a coding problem; null when it wasn't run. */
    @Column(name = "code_tests_passed")
    private Integer testsPassed;
    @Column(name = "code_tests_total")
    private Integer testsTotal;

    /** The run's outcome as told to the interviewer: counts and failing tests, or the compile error. */
    @Column(name = "code_test_summary", columnDefinition = "TEXT")
    private String testSummary;

    protected TurnCode()
    {
    }

    public TurnCode(CodeLanguage language, String source)
    {
        this.language = language;
        this.source = source;
    }

    /** Hibernate leaves an all-null embeddable as an instance on some paths; treat that as absent. */
    static boolean present(TurnCode code)
    {
        return code != null && code.language != null && code.source != null && !code.source.isBlank();
    }

    /** Records the result of running the submitted code against the problem's tests. */
    public void recordTests(Integer passed, Integer total, String summary)
    {
        this.testsPassed = passed;
        this.testsTotal = total;
        this.testSummary = summary;
    }

    public CodeLanguage getLanguage() { return language; }

    public Integer getTestsPassed() { return testsPassed; }

    public Integer getTestsTotal() { return testsTotal; }

    public String getTestSummary() { return testSummary; }

    public String getSource() { return source; }
}
