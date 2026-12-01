package com.mockinterviewer.code;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mockinterviewer.ai.AiOutputs.CodeMethod;
import com.mockinterviewer.ai.AiOutputs.CodeParameter;
import com.mockinterviewer.ai.AiOutputs.CodeSignature;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.CompareMode;
import com.mockinterviewer.ai.AiOutputs.ProblemLanguage;
import com.mockinterviewer.ai.AiOutputs.ProblemTest;
import com.mockinterviewer.ai.AiOutputs.ValueType;
import com.mockinterviewer.code.CodeResults.CaseStatus;
import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeResults.RunStatus;
import com.mockinterviewer.interview.CodeLanguage;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

/**
 * Runs real code: local processes always (the backend's JDK and the local python3), and Docker too when it is
 * running (its images must already be pulled).
 */
class CodeRunnerTest
{

    private static final CodeRunner LOCAL = runner(CodeRunnerProperties.Mode.LOCAL, 15);
    static final String JAVA_TWO_SUM = """
            import java.util.*;

            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    Map<Integer, Integer> seen = new HashMap<>();
                    for (int i = 0; i < nums.length; i++) {
                        Integer j = seen.get(target - nums[i]);
                        if (j != null) return new int[] {i, j};
                        seen.put(nums[i], i);
                    }
                    System.out.println("none");
                    return new int[0];
                }
            }
            """;
    static final String PYTHON_TWO_SUM = """
            class Solution:
                def twoSum(self, nums: List[int], target: int) -> List[int]:
                    seen = {}
                    for i, n in enumerate(nums):
                        if target - n in seen:
                            return [seen[target - n], i]
                        seen[n] = i
                    print("none")
                    return []
            """;

    private static CodeRunner runner(CodeRunnerProperties.Mode mode, int timeout)
    {
        CodeSandbox sandbox = new CodeSandbox(new CodeRunnerProperties(mode, null, null, null, null, timeout, null,
                "./target/code-runs"));
        return new CodeRunner(sandbox, new CodeChecker(sandbox));
    }

    static Stream<Arguments> backends()
    {
        CodeRunner docker = runner(CodeRunnerProperties.Mode.DOCKER, 30);
        boolean dockerReady = docker.cannotRun(twoSum(ProblemLanguage.JAVA), CodeLanguage.JAVA) == null;
        return dockerReady ? Stream.of(Arguments.of("local", runner(CodeRunnerProperties.Mode.LOCAL, 15)),
                Arguments.of("docker", docker)) : Stream.of(Arguments.of("local", runner(CodeRunnerProperties.Mode.LOCAL, 15)));
    }

    static CodingProblem twoSum(ProblemLanguage language)
    {
        return new CodingProblem("Hashing", "Two Sum", "", "", List.of(), List.of(),
                new CodeSignature("Solution", List.of(new CodeMethod("twoSum",
                        List.of(new CodeParameter("nums", ValueType.INT_ARRAY), new CodeParameter("target", ValueType.INT)),
                        ValueType.INT_ARRAY))),
                language,
                List.of(new ProblemTest("[[2,7,11,15],9]", "[0,1]", false),
                        new ProblemTest("[[3,2,4],6]", "[1,2]", false),
                        new ProblemTest("[[3,3],6]", "[0,1]", true)),
                CompareMode.ANY_ORDER, null);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("backends")
    void aCorrectSolutionPassesInBothLanguages(String name, CodeRunner runner)
    {
        RunResult java = runner.run(twoSum(ProblemLanguage.JAVA), CodeLanguage.JAVA, JAVA_TWO_SUM, true);
        assertThat(java.status()).as(java.message()).isEqualTo(RunStatus.PASSED);
        assertThat(java.passed()).isEqualTo(3);
        assertThat(java.cases().getFirst().input()).isEqualTo("nums = [2,7,11,15], target = 9");

        assumeTrue(new CodeSandbox(new CodeRunnerProperties(null, null, null, null, null, null, null, null))
                .localPythonAvailable() || name.equals("docker"));
        RunResult python = runner.run(twoSum(ProblemLanguage.PYTHON), CodeLanguage.PYTHON, PYTHON_TWO_SUM, false);
        assertThat(python.status()).as(python.message()).isEqualTo(RunStatus.PASSED);
        assertThat(python.total()).as("visible tests only").isEqualTo(2);
    }

    @Test
    void wrongAnswersErrorsAndPrintsAreReportedPerTest()
    {
        String code = JAVA_TWO_SUM.replace("return new int[] {i, j};",
                "{ if (nums.length == 2) throw new IllegalStateException(\"boom\"); return new int[] {i, i}; }");
        RunResult r = LOCAL.run(twoSum(ProblemLanguage.JAVA), CodeLanguage.JAVA, code, true);
        assertThat(r.status()).isEqualTo(RunStatus.FAILED);
        assertThat(r.cases()).extracting(CodeResults.CaseResult::status)
                .containsExactly(CaseStatus.WRONG_ANSWER, CaseStatus.WRONG_ANSWER, CaseStatus.ERROR);
        assertThat(r.cases().getFirst().output()).isEqualTo("[1,1]");
        assertThat(r.cases().get(2).error()).contains("IllegalStateException: boom").contains("Solution.twoSum");
        assertThat(CodeRunner.summary(r)).startsWith("0 of 3 tests passed (2 examples, 1 hidden)");
    }

    @Test
    void compileErrorsComeWithTheirLine()
    {
        RunResult r = LOCAL.run(twoSum(ProblemLanguage.JAVA), CodeLanguage.JAVA,
                JAVA_TWO_SUM.replace("seen.put(nums[i], i);", "seen.put(nums[i], i)"), false);
        assertThat(r.status()).isEqualTo(RunStatus.COMPILE_ERROR);
        assertThat(r.diagnostics()).first().satisfies(d ->
        {
            assertThat(d.line()).isEqualTo(9);
            assertThat(d.message()).contains("';' expected");
        });
    }

    @Test
    void anInfiniteLoopHitsTheTimeLimit()
    {
        CodeRunner fast = runner(CodeRunnerProperties.Mode.LOCAL, 4);
        RunResult r = fast.run(twoSum(ProblemLanguage.JAVA), CodeLanguage.JAVA,
                JAVA_TWO_SUM.replace("Map<Integer, Integer> seen", "while (nums.length == 3) { } Map<Integer, Integer> seen"),
                true);
        assertThat(r.status()).isEqualTo(RunStatus.FAILED);
        assertThat(r.cases()).extracting(CodeResults.CaseResult::status)
                .containsExactly(CaseStatus.PASSED, CaseStatus.TIMEOUT, CaseStatus.NOT_RUN);
    }

    @Test
    void treeNodesGivenByValueAreFoundInTheTree()
    {
        CodingProblem lca = new CodingProblem("Trees", "LCA", "", "", List.of(), List.of(),
                new CodeSignature("Solution", List.of(new CodeMethod("lowestCommonAncestor",
                        List.of(new CodeParameter("root", ValueType.TREE_NODE), new CodeParameter("p", ValueType.TREE_NODE),
                                new CodeParameter("q", ValueType.TREE_NODE)), ValueType.TREE_NODE))),
                ProblemLanguage.JAVA,
                List.of(new ProblemTest("[[3,5,1,6,2,0,8,null,null,7,4],5,1]", "3", false),
                        new ProblemTest("[[3,5,1,6,2,0,8,null,null,7,4],5,4]", "[5,6,2,null,null,7,4]", false)),
                CompareMode.EXACT, null);
        String code = """
                class Solution {
                    public TreeNode lowestCommonAncestor(TreeNode root, TreeNode p, TreeNode q) {
                        if (root == null || root == p || root == q) return root;
                        TreeNode l = lowestCommonAncestor(root.left, p, q), r = lowestCommonAncestor(root.right, p, q);
                        return l == null ? r : r == null ? l : root;
                    }
                }
                """;
        RunResult r = LOCAL.run(lca, CodeLanguage.JAVA, code, true);
        assertThat(r.status()).as(r.message() + r.cases()).isEqualTo(RunStatus.PASSED);
    }

    @Test
    void designProblemsRunTheirCallsInOrder()
    {
        CodingProblem stack = new CodingProblem("Design", "Min Stack", "", "", List.of(), List.of(),
                new CodeSignature("MinStack", List.of(new CodeMethod("MinStack", List.of(), ValueType.VOID),
                        new CodeMethod("push", List.of(new CodeParameter("val", ValueType.INT)), ValueType.VOID),
                        new CodeMethod("getMin", List.of(), ValueType.INT),
                        new CodeMethod("pop", List.of(), ValueType.VOID))),
                ProblemLanguage.PYTHON,
                List.of(new ProblemTest("[[\"MinStack\",[]],[\"push\",[3]],[\"push\",[1]],[\"getMin\",[]],[\"pop\",[]],[\"getMin\",[]]]",
                        "[null,null,null,1,null,3]", false)),
                CompareMode.EXACT, null);
        String python = """
                class MinStack:
                    def __init__(self):
                        self.items = []

                    def push(self, val: int) -> None:
                        self.items.append((val, min(val, self.items[-1][1]) if self.items else val))

                    def getMin(self) -> int:
                        return self.items[-1][1]

                    def pop(self) -> None:
                        self.items.pop()
                """;
        assumeTrue(new CodeSandbox(new CodeRunnerProperties(null, null, null, null, null, null, null, null))
                .localPythonAvailable());
        RunResult r = LOCAL.run(stack, CodeLanguage.PYTHON, python, true);
        assertThat(r.status()).as(r.message() + r.cases()).isEqualTo(RunStatus.PASSED);
        assertThat(r.cases().getFirst().input()).isEqualTo("MinStack(), push(3), push(1), getMin(), pop(), getMin()");

        RunResult broken = LOCAL.run(stack, CodeLanguage.PYTHON, python.replace("self.items.pop()", "self.items.pop("),
                true);
        assertThat(broken.status()).isEqualTo(RunStatus.COMPILE_ERROR);
        assertThat(broken.diagnostics().getFirst().line()).isEqualTo(12);
    }

    @Test
    void theReferenceSolutionCorrectsHiddenExpectedOutputs()
    {
        CodingProblem wrongHidden = twoSum(ProblemLanguage.JAVA).withTests(List.of(
                new ProblemTest("[[2,7,11,15],9]", "[0,1]", false),
                new ProblemTest("[[1,5,3],8]", "[0,2]", true)), CompareMode.ANY_ORDER, JAVA_TWO_SUM);
        CodingProblem verified = LOCAL.verify(wrongHidden);
        assertThat(verified.tests()).extracting(ProblemTest::expected).containsExactly("[0,1]", "[2,1]");

        CodingProblem badReference = wrongHidden.withTests(wrongHidden.tests(), CompareMode.ANY_ORDER,
                JAVA_TWO_SUM.replace("return new int[] {i, j};", "return new int[] {0, 0};"));
        assertThat(LOCAL.verify(badReference).tests()).as("disagreeing hidden test dropped, the example kept")
                .extracting(ProblemTest::expected).containsExactly("[0,1]");
    }

    @Test
    void anInterviewersCheckComparesTheCandidateWithTheReferenceOnItsOwnInputs()
    {
        String max = """
                class Solution {
                    public int largest(int[] nums) {
                        int best = %s;
                        for (int n : nums) best = Math.max(best, n);
                        return best;
                    }
                }
                """;
        CodingProblem problem = new CodingProblem("Arrays", "Largest", "", "", List.of(), List.of(),
                new CodeSignature("Solution", List.of(new CodeMethod("largest",
                        List.of(new CodeParameter("nums", ValueType.INT_ARRAY)), ValueType.INT))),
                ProblemLanguage.JAVA, List.of(new ProblemTest("[[1,5,2]]", "5", false)), CompareMode.EXACT,
                max.formatted("Integer.MIN_VALUE"));

        // Starting from 0 really is wrong for all-negative input; the reference says what is right.
        List<CodeResults.CaseResult> wrong = LOCAL.check(problem, CodeLanguage.JAVA, max.formatted("0"),
                List.of("[[-3,-1]]", "[[4,2]]", "[1,2]", "{}"));
        assertThat(wrong).extracting(CodeResults.CaseResult::status)
                .as("inputs that aren't one argument list are skipped")
                .containsExactly(CaseStatus.WRONG_ANSWER, CaseStatus.PASSED);
        assertThat(wrong.getFirst().output()).isEqualTo("0");
        assertThat(wrong.getFirst().expected()).isEqualTo("-1");
        assertThat(CodeRunner.checkSummary(wrong)).isEqualTo("""
                - nums = [-3,-1] -> returned 0, but the reference solution returns -1 (wrong)
                - nums = [4,2] -> returned 4, the same as the reference solution (correct)""");

        // Without a reference there is nothing to compare with: the output alone.
        CodingProblem noReference = problem.withTests(problem.tests(), problem.compare(), null);
        assertThat(LOCAL.check(noReference, CodeLanguage.JAVA, max.formatted("0"), List.of("[[-3,-1]]")))
                .singleElement().satisfies(c ->
                {
                    assertThat(c.status()).isEqualTo(CaseStatus.RAN);
                    assertThat(c.output()).isEqualTo("0");
                });
        assertThat(LOCAL.check(problem, CodeLanguage.JAVA, "class Solution {", List.of("[[1]]")))
                .as("compile errors reach the interviewer through the test results").isEmpty();
    }

    @Test
    void theCheckerFindsJavaErrorsWithoutRunningAnything()
    {
        CodeSandbox sandbox = new CodeSandbox(new CodeRunnerProperties(CodeRunnerProperties.Mode.OFF, null, null, null,
                null, null, null, null));
        CodeChecker checker = new CodeChecker(sandbox);
        assertThat(checker.check(CodeLanguage.JAVA, JAVA_TWO_SUM)).isEmpty();
        assertThat(checker.check(CodeLanguage.JAVA, "// class TreeNode {}\nclass Solution { int depth(TreeNode n) { return n.val; } }"))
                .as("node classes are provided").isEmpty();
        assertThat(checker.check(CodeLanguage.JAVA, "class Solution { int f() { return x; } }"))
                .singleElement().satisfies(d ->
                {
                    assertThat(d.message()).contains("cannot find symbol").contains("variable x");
                    assertThat(d.from()).isEqualTo(34);
                });
    }
}
