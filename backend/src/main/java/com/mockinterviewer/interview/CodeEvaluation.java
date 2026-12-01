package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.code.CodeResults.CaseResult;
import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeRunner;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Running a coding-round answer's code for the interviewer: all tests on submit, earlier check inputs again on
 * revised code, and inputs the interviewer asks about before deciding. Results are recorded on the turn; nothing
 * here calls the AI or touches a repository.
 */
@Component
@RequiredArgsConstructor
class CodeEvaluation
{

    private final CodeRunner codeRunner;

    /**
     * Revised code for a coding problem is run again on the inputs the interviewer checked earlier in the question
     * (like tests of their own), so a fix, or a regression, is shown to them without asking. Returns the inputs run.
     */
    List<String> recheckOnSubmit(Interview interview, InterviewTurn current, TurnCode code)
    {
        InterviewQuestion question = current.getPlannedQuestion();
        if (code == null || question == null || question.getProblem() == null)
        {
            return List.of();
        }
        List<String> earlier = new ArrayList<>();
        for (InterviewTurn t : interview.getTurns())
        {
            if (t != current && t.getPlannedQuestion() == question)
            {
                t.getCheckInputs().stream().filter(i -> !earlier.contains(i)).forEach(earlier::add);
            }
        }
        List<String> inputs = codeRunner.usableInputs(question.getProblem(), earlier);
        if (inputs.isEmpty())
        {
            return List.of();
        }
        List<CaseResult> checks = codeRunner.check(question.getProblem(), code.getLanguage(), code.getSource(), inputs,
                inputs.size());
        current.recordCodeChecks(inputs, checks);
        return checks.isEmpty() ? List.of() : inputs;
    }

    /**
     * The turn holding the latest code for the question {@code current} belongs to, when the interviewer could run
     * it on inputs of their own: a coding problem with a signature, code in Java or Python, and a sandbox to run in.
     */
    Optional<InterviewTurn> checkableCode(Interview interview, InterviewTurn current)
    {
        InterviewQuestion question = current.getPlannedQuestion();
        if (question == null || question.getProblem() == null || question.getProblem().signature() == null
                || codeRunner.cannotCheck() != null)
        {
            return Optional.empty();
        }
        InterviewTurn latest = null;
        for (InterviewTurn t : interview.getTurns())
        {
            if (!t.isDropped() && t.hasCode() && t.getPlannedQuestion() == question)
            {
                latest = t;
            }
        }
        if (latest == null || (latest.getCode().getLanguage() != CodeLanguage.JAVA
                && latest.getCode().getLanguage() != CodeLanguage.PYTHON))
        {
            return Optional.empty();
        }
        return Optional.of(latest);
    }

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

    /**
     * Runs the question's latest code ({@code latest}, from {@link #checkableCode}) on the inputs the interviewer
     * asked about ({@code requested}), together with those already re-run this turn ({@code rechecked}), and records
     * the results on {@code current}. False when nothing new ran, so the interviewer's first decision stands.
     */
    boolean runChecks(InterviewTurn current, InterviewTurn latest, List<String> requested, List<String> rechecked)
    {
        if (requested.isEmpty())
        {
            return false;
        }
        TurnCode code = latest.getCode();
        CodingProblem problem = current.getPlannedQuestion().getProblem();
        List<String> inputs = new ArrayList<>(rechecked);
        codeRunner.usableInputs(problem, requested).stream().filter(i -> !inputs.contains(i)).forEach(inputs::add);
        List<CaseResult> checks = inputs.size() > rechecked.size()
                ? codeRunner.check(problem, code.getLanguage(), code.getSource(), inputs, inputs.size())
                : List.of();
        if (checks.isEmpty())
        {
            return false;
        }
        current.recordCodeChecks(inputs, checks);
        return true;
    }
}
