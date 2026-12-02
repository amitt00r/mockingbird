package com.mockinterviewer.interview;

import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Running a coding-round answer's code for the interviewer: all the problem's tests on submit, recorded on the turn.
 * Nothing here calls the AI or touches a repository.
 */
@Component
@RequiredArgsConstructor
class CodeEvaluation
{

    private final CodeRunner codeRunner;

    /**
     * Code submitted for a coding problem is run against all its tests (hidden ones included) before Claude reads
     * it, so the interviewer knows whether it works. Nothing is recorded when it can't be run.
     */
    void runTestsOnSubmit(InterviewTurn turn, TurnCode code)
    {
        InterviewQuestion question = turn.getPlannedQuestion();
        if (code == null || question == null || question.getProblem() == null)
        {
            return;
        }
        RunResult result = codeRunner.run(question.getProblem(), code.getLanguage(), code.getSource(), true);
        String summary = CodeRunner.summary(result);
        if (summary != null)
        {
            code.recordTests(result.ran() ? result.passed() : null, result.ran() ? result.total() : null, summary);
        }
    }
}
