package com.mockinterviewer.code;

import java.util.List;

/** What checking and running code returns; sent to the browser as is. */
public final class CodeResults
{

    private CodeResults()
    {
    }

    /**
     * A compile or syntax error. {@code line} and {@code column} are 1-based; {@code from}/{@code to} are character
     * offsets into the source when known, else -1.
     */
    public record Diagnostic(int line, int column, int from, int to, String message)
    {
    }

    public enum RunStatus
    {
        /** Every test passed. */
        PASSED,
        /** It ran, and at least one test failed. */
        FAILED,
        COMPILE_ERROR,
        /** The code couldn't be run at all: the class or method is missing, or the run crashed or timed out early. */
        ERROR,
        /** Running code isn't possible here (Docker missing, problem without tests, SQL...). */
        UNAVAILABLE
    }

    public enum CaseStatus
    {
        PASSED,
        WRONG_ANSWER,
        ERROR,
        TIMEOUT,
        NOT_RUN,
        /** It returned a value, with nothing to compare it with (an interviewer's check without a reference result). */
        RAN
    }

    /** One test: {@code input} as parameter assignments, values as JSON. */
    public record CaseResult(int index, boolean hidden, String input, String expected, String output,
            CaseStatus status, String error, String stdout, Double millis)
    {
    }

    public record RunResult(RunStatus status, String message, List<Diagnostic> diagnostics, List<CaseResult> cases,
            int passed, int total)
    {

        static RunResult unavailable(String message)
        {
            return new RunResult(RunStatus.UNAVAILABLE, message, List.of(), List.of(), 0, 0);
        }

        static RunResult compileError(List<Diagnostic> diagnostics)
        {
            return new RunResult(RunStatus.COMPILE_ERROR, diagnostics.size() == 1 ? "1 compile error"
                    : diagnostics.size() + " compile errors", diagnostics, List.of(), 0, 0);
        }

        /** Whether the tests ran (so {@code passed}/{@code total} mean something). */
        public boolean ran()
        {
            return status == RunStatus.PASSED || status == RunStatus.FAILED;
        }
    }
}
