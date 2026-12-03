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
    void aRoundTripPassesAnyEncodingThatDecodesBack()
    {
        CodingProblem codec = new CodingProblem("Strings", "Codec", "", "", List.of(), List.of(),
                new CodeSignature("Codec", List.of(
                        new CodeMethod("encode", List.of(new CodeParameter("strs", ValueType.STRING_LIST)), ValueType.STRING),
                        new CodeMethod("decode", List.of(new CodeParameter("s", ValueType.STRING)), ValueType.STRING_LIST))),
                ProblemLanguage.JAVA,
                List.of(new ProblemTest("[[\"a#b\",\"\",\"c\"]]", "[\"a#b\",\"\",\"c\"]", false),
                        new ProblemTest("[[]]", "[]", true)),
                CompareMode.ROUND_TRIP, null);
        String java = """
                import java.util.*;

                class Codec {
                    public String encode(List<String> strs) {
                        StringBuilder sb = new StringBuilder();
                        for (String s : strs) sb.append(s.length()).append('/').append(s);
                        return sb.toString();
                    }

                    public List<String> decode(String s) {
                        List<String> out = new ArrayList<>();
                        for (int i = 0; i < s.length(); ) {
                            int slash = s.indexOf('/', i), n = Integer.parseInt(s.substring(i, slash));
                            out.add(s.substring(slash + 1, slash + 1 + n));
                            i = slash + 1 + n;
                        }
                        return out;
                    }
                }
                """;
        RunResult r = LOCAL.run(codec, CodeLanguage.JAVA, java, true);
        assertThat(r.status()).as(r.message() + r.cases()).isEqualTo(RunStatus.PASSED);
        assertThat(r.cases().getFirst().input()).isEqualTo("strs = [\"a#b\",\"\",\"c\"]");

        String lossy = java.replace("return out;", "return new ArrayList<>();");
        assertThat(LOCAL.run(codec, CodeLanguage.JAVA, lossy, true).cases()).extracting(CodeResults.CaseResult::status)
                .as("a value that doesn't survive the trip fails").containsExactly(CaseStatus.WRONG_ANSWER, CaseStatus.PASSED);

        assumeTrue(new CodeSandbox(new CodeRunnerProperties(null, null, null, null, null, null, null, null))
                .localPythonAvailable());
        String python = """
                class Codec:
                    def encode(self, strs: List[str]) -> str:
                        return "".join("%d/%s" % (len(s), s) for s in strs)

                    def decode(self, s: str) -> List[str]:
                        out, i = [], 0
                        while i < len(s):
                            slash = s.index("/", i)
                            n = int(s[i:slash])
                            out.append(s[slash + 1:slash + 1 + n])
                            i = slash + 1 + n
                        return out
                """;
        RunResult py = LOCAL.run(codec, CodeLanguage.PYTHON, python, true);
        assertThat(py.status()).as(py.message() + py.cases()).isEqualTo(RunStatus.PASSED);
        RunResult cheat = LOCAL.run(codec, CodeLanguage.PYTHON, """
                class Codec:
                    saved = None

                    def encode(self, strs: List[str]) -> str:
                        self.saved = strs
                        return ""

                    def decode(self, s: str) -> List[str]:
                        return self.saved or []
                """, true);
        assertThat(cheat.cases().getFirst().status()).as("decode runs on a new instance").isEqualTo(CaseStatus.WRONG_ANSWER);
    }

    @Test
    void newNodesFailsAResultThatReusesTheInput()
    {
        CodingProblem clone = new CodingProblem("Graphs", "Clone Graph", "", "", List.of(), List.of(),
                new CodeSignature("Solution", List.of(new CodeMethod("cloneGraph",
                        List.of(new CodeParameter("node", ValueType.GRAPH_NODE)), ValueType.GRAPH_NODE))),
                ProblemLanguage.JAVA,
                List.of(new ProblemTest("[[[2,3],[1,3],[1,2]]]", "[[2,3],[1,3],[1,2]]", false),
                        new ProblemTest("[[]]", "null", true)),
                CompareMode.NEW_NODES, null);
        String java = """
                import java.util.*;

                class Solution {
                    private final Map<Node, Node> copies = new HashMap<>();

                    public Node cloneGraph(Node node) {
                        if (node == null) return null;
                        Node copy = copies.get(node);
                        if (copy != null) return copy;
                        copy = new Node(node.val);
                        copies.put(node, copy);
                        for (Node n : node.neighbors) copy.neighbors.add(cloneGraph(n));
                        return copy;
                    }
                }
                """;
        RunResult r = LOCAL.run(clone, CodeLanguage.JAVA, java, true);
        assertThat(r.status()).as(r.message() + r.cases()).isEqualTo(RunStatus.PASSED);

        RunResult same = LOCAL.run(clone, CodeLanguage.JAVA,
                "class Solution { public Node cloneGraph(Node node) { return node; } }", true);
        assertThat(same.cases().getFirst().status()).isEqualTo(CaseStatus.ERROR);
        assertThat(same.cases().getFirst().error()).isEqualTo("The result reuses nodes of the input. Build new nodes (a deep copy).");
        assertThat(same.cases().get(1).status()).as("an empty graph has no nodes to reuse").isEqualTo(CaseStatus.PASSED);

        assumeTrue(new CodeSandbox(new CodeRunnerProperties(null, null, null, null, null, null, null, null))
                .localPythonAvailable());
        RunResult py = LOCAL.run(clone, CodeLanguage.PYTHON, """
                class Solution:
                    def cloneGraph(self, node):
                        copies = {}

                        def copy(n):
                            if n not in copies:
                                copies[n] = Node(n.val)
                                copies[n].neighbors = [copy(m) for m in n.neighbors]
                            return copies[n]
                        return copy(node) if node else None
                """, true);
        assertThat(py.status()).as(py.message() + py.cases()).isEqualTo(RunStatus.PASSED);
        RunResult pySame = LOCAL.run(clone, CodeLanguage.PYTHON, """
                class Solution:
                    def cloneGraph(self, node):
                        return node
                """, true);
        assertThat(pySame.cases().getFirst().error()).isEqualTo("The result reuses nodes of the input. Build new nodes (a deep copy).");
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
