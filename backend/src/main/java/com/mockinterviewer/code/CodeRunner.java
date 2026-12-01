package com.mockinterviewer.code;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mockinterviewer.ai.AiOutputs.CodeMethod;
import com.mockinterviewer.ai.AiOutputs.CodeParameter;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.AiOutputs.ProblemLanguage;
import com.mockinterviewer.ai.AiOutputs.ProblemTest;
import com.mockinterviewer.ai.AiOutputs.ValueType;
import com.mockinterviewer.code.CodeResults.CaseResult;
import com.mockinterviewer.code.CodeResults.CaseStatus;
import com.mockinterviewer.code.CodeResults.Diagnostic;
import com.mockinterviewer.code.CodeResults.RunResult;
import com.mockinterviewer.code.CodeResults.RunStatus;
import com.mockinterviewer.interview.CodeLanguage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Runs a candidate's solution to a coding problem against its tests in the {@link CodeSandbox}: writes the code,
 * the signature (spec.json), the test inputs (tests.json) and the harness for its language into a fresh directory,
 * runs it, and compares each returned value with the expected one ({@link OutputComparator}). Compile errors come
 * from the {@link CodeChecker} first, so the sandbox only runs code that compiles. Also checks the expected outputs
 * Claude wrote against Claude's reference solution when a problem is planned ({@link #verify}).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CodeRunner
{

    public static final String RESULT = "@@RESULT@@";
    public static final String FATAL = "@@FATAL@@";
    public static final String SYNTAX = "@@SYNTAX@@";
    public static final int MAX_SHOWN = 2_000;
    public static final Pattern JAVAC_ERROR = Pattern.compile("^(?:.*/)?(\\w+\\.java):(\\d+): error: (.*)$", Pattern.MULTILINE);
    public static final Set<ValueType> NODE_RETURNS = Set.of(ValueType.TREE_NODE, ValueType.LIST_NODE);

    /** The most inputs one interviewer's check runs. */
    public static final int MAX_CHECKS = 5;

    private final CodeSandbox sandbox;
    private final CodeChecker checker;
    private final ObjectMapper json = new ObjectMapper();

    /** Null when {@code problem}'s tests can be run in {@code language}; otherwise why not. */
    public String cannotRun(CodingProblem problem, CodeLanguage language)
    {
        if (problem == null || !problem.hasTests())
        {
            return "This problem has no tests to run.";
        }
        if (language != CodeLanguage.JAVA && language != CodeLanguage.PYTHON)
        {
            return "Only Java and Python code can be run.";
        }
        return sandbox.unavailableReason();
    }

    /** Null when code can be run at all here (for {@link #check}); otherwise why not. */
    public String cannotCheck()
    {
        return sandbox.unavailableReason();
    }

    /** Runs the visible tests ({@code includeHidden} false) or all of them. */
    public RunResult run(CodingProblem problem, CodeLanguage language, String source, boolean includeHidden)
    {
        String reason = cannotRun(problem, language);
        if (reason != null)
        {
            return RunResult.unavailable(reason);
        }
        List<Diagnostic> errors = checker.check(language, source);
        if (!errors.isEmpty())
        {
            return RunResult.compileError(errors);
        }
        List<ProblemTest> tests = problem.tests().stream().filter(t -> includeHidden || !t.hidden()).toList();
        if (tests.isEmpty())
        {
            return RunResult.unavailable("This problem has no tests to run.");
        }
        long start = System.nanoTime();
        Raw raw = execute(problem, language, source, tests);
        RunResult result = judge(problem, tests, raw);
        log.info("Ran {} {} tests in {} ms: {} ({}/{} passed)", tests.size(), language,
                (System.nanoTime() - start) / 1_000_000, result.status(), result.passed(), result.total());
        return result;
    }

    /**
     * Checks a newly written problem's expected outputs against its reference solution. Tests the reference
     * agrees with are kept; when it agrees with every visible test (the examples the candidate sees), its outputs
     * replace Claude's on the hidden tests where they differ (code is more reliable than mental arithmetic);
     * otherwise disagreeing tests are dropped. When the reference can't be run (no Docker, compile error) the
     * problem is returned unchanged.
     */
    public CodingProblem verify(CodingProblem problem)
    {
        return verification(problem).problem();
    }

    /** What {@link #verify} found: the reference couldn't be checked, disagreed with a visible example, or agreed. */
    public enum VerifyStatus
    {
        /** Not run: no tests or reference, no runtime available, or the reference didn't compile or run. */
        UNVERIFIED,
        /** Ran, but disagreed with at least one visible example (the examples or the reference are wrong). */
        DISAGREES,
        /** Ran and agreed with every visible example; hidden tests were corrected or dropped to match it. */
        VERIFIED
    }

    public record Verification(CodingProblem problem, VerifyStatus status)
    {
    }

    /** As {@link #verify}, also saying how it went. */
    public Verification verification(CodingProblem problem)
    {
        if (problem == null || !problem.hasTests() || problem.referenceSolution() == null
                || problem.referenceSolution().isBlank())
        {
            return new Verification(problem, VerifyStatus.UNVERIFIED);
        }
        CodeLanguage language = problem.language() == ProblemLanguage.PYTHON ? CodeLanguage.PYTHON : CodeLanguage.JAVA;
        if (cannotRun(problem, language) != null)
        {
            log.info("Problem \"{}\": tests not verified ({})", problem.title(), cannotRun(problem, language));
            return new Verification(problem, VerifyStatus.UNVERIFIED);
        }
        List<Diagnostic> errors = checker.check(language, problem.referenceSolution());
        if (!errors.isEmpty())
        {
            log.warn("Problem \"{}\": the reference solution doesn't compile ({}); tests kept unverified",
                    problem.title(), errors.getFirst().message());
            return new Verification(problem, VerifyStatus.UNVERIFIED);
        }
        Raw raw = execute(problem, language, problem.referenceSolution(), problem.tests());
        if (raw.fatal != null || raw.results.isEmpty())
        {
            log.warn("Problem \"{}\": the reference solution didn't run ({}); tests kept unverified", problem.title(),
                    raw.fatal != null ? raw.fatal : raw.stderr);
            return new Verification(problem, VerifyStatus.UNVERIFIED);
        }
        boolean visibleAgree = true;
        List<Boolean> agree = new ArrayList<>();
        for (int i = 0; i < problem.tests().size(); i++)
        {
            ProblemTest test = problem.tests().get(i);
            JsonNode result = raw.results.get(i);
            boolean ok = result != null && result.path("ok").asBoolean() && passes(problem, test, result.get("value"));
            agree.add(ok);
            if (!test.hidden() && !ok)
            {
                visibleAgree = false;
            }
        }
        List<ProblemTest> kept = new ArrayList<>();
        int replaced = 0;
        int dropped = 0;
        for (int i = 0; i < problem.tests().size(); i++)
        {
            ProblemTest test = problem.tests().get(i);
            JsonNode result = raw.results.get(i);
            if (agree.get(i))
            {
                kept.add(test);
            }
            else if (visibleAgree && test.hidden() && result != null && result.path("ok").asBoolean())
            {
                kept.add(new ProblemTest(test.input(), result.get("value").toString(), true));
                replaced++;
            }
            else if (!test.hidden() && result != null)
            {
                // A visible example the reference disagrees with stays: the candidate sees it on screen.
                kept.add(test);
            }
            else
            {
                dropped++;
            }
        }
        log.info("Problem \"{}\": {} tests verified by the reference solution ({} expected outputs corrected, {} dropped)",
                problem.title(), kept.size(), replaced, dropped);
        return new Verification(problem.withTests(kept, problem.compare(), problem.referenceSolution()),
                visibleAgree ? VerifyStatus.VERIFIED : VerifyStatus.DISAGREES);
    }

    /**
     * Runs the candidate's code on inputs the interviewer chose (to settle whether it really fails on, say, negative
     * numbers), with the reference solution's output on each as the expected value. Inputs that aren't argument
     * lists for the problem are skipped. Empty when nothing could be run (no sandbox, compile errors, no usable
     * input): compile errors already reach the interviewer through the test results.
     */
    public List<CaseResult> check(CodingProblem problem, CodeLanguage language, String source, List<String> inputs)
    {
        return check(problem, language, source, inputs, MAX_CHECKS);
    }

    /** As above, running at most {@code max} inputs (earlier checks run again on revised code, plus new ones). */
    public List<CaseResult> check(CodingProblem problem, CodeLanguage language, String source, List<String> inputs,
            int max)
    {
        if (problem == null || problem.signature() == null || inputs == null || inputs.isEmpty()
                || (language != CodeLanguage.JAVA && language != CodeLanguage.PYTHON)
                || sandbox.unavailableReason() != null || !checker.check(language, source).isEmpty())
        {
            return List.of();
        }
        List<ProblemTest> tests = usableInputs(problem, inputs, max).stream()
                .map(i -> new ProblemTest(i, null, false)).toList();
        if (tests.isEmpty())
        {
            return List.of();
        }
        List<JsonNode> reference = referenceOutputs(problem, tests);
        Raw raw = execute(problem, language, source, tests);
        if (!raw.compileErrors.isEmpty())
        {
            return List.of();
        }
        List<CaseResult> cases = new ArrayList<>();
        boolean timeoutMarked = false;
        for (int i = 0; i < tests.size(); i++)
        {
            ProblemTest test = tests.get(i);
            JsonNode r = raw.results.get(i);
            JsonNode ref = reference.get(i);
            boolean refOk = ref != null && ref.path("ok").asBoolean();
            String refFailed = ref != null && !refOk
                    ? "The reference solution also fails on this input, so it is probably outside the problem's constraints."
                    : null;
            String expected = refOk ? valueText(ref) : null;
            CaseStatus status;
            String output = null;
            String error = refFailed;
            String stdout = null;
            Double millis = null;
            if (r == null)
            {
                status = raw.timedOut && !timeoutMarked ? CaseStatus.TIMEOUT : CaseStatus.NOT_RUN;
                timeoutMarked |= status == CaseStatus.TIMEOUT;
                if (status == CaseStatus.TIMEOUT)
                {
                    error = "Time limit exceeded: the run was stopped (an infinite loop, or too slow for the input).";
                }
            }
            else
            {
                stdout = r.path("stdout").asText("");
                if (r.has("ms"))
                {
                    millis = Math.round(r.path("ms").asDouble() * 100) / 100.0;
                }
                if (r.path("ok").asBoolean())
                {
                    output = valueText(r);
                    status = !refOk ? CaseStatus.RAN
                            : passes(problem, new ProblemTest(test.input(), expected, false), r.get("value"))
                                    ? CaseStatus.PASSED : CaseStatus.WRONG_ANSWER;
                }
                else
                {
                    status = CaseStatus.ERROR;
                    error = r.path("error").asText("Error") + (refFailed == null ? "" : "\n" + refFailed);
                }
            }
            cases.add(new CaseResult(i, false, describeInput(problem, test.input()), expected, shorten(output), status,
                    shorten(error), stdout == null || stdout.isEmpty() ? null : shorten(stdout), millis));
        }
        log.info("Interviewer check: ran {} {} inputs: {}", tests.size(), language,
                cases.stream().map(c -> c.status().name()).toList());
        return cases;
    }

    /** The inputs {@link #check} runs, in order: argument lists for the problem, without repeats, at most {@link #MAX_CHECKS}. */
    public List<String> usableInputs(CodingProblem problem, List<String> inputs)
    {
        return usableInputs(problem, inputs, MAX_CHECKS);
    }

    private List<String> usableInputs(CodingProblem problem, List<String> inputs, int max)
    {
        if (problem == null || problem.signature() == null || inputs == null)
        {
            return List.of();
        }
        return inputs.stream().map(String::strip).filter(i -> usableInput(problem, i)).distinct().limit(max)
                .toList();
    }

    /** An argument list for a function problem (one per parameter), or a list of calls for a design problem. */
    private boolean usableInput(CodingProblem problem, String input)
    {
        JsonNode node;
        try
        {
            node = json.readTree(input);
        }
        catch (JsonProcessingException e)
        {
            return false;
        }
        if (node == null || !node.isArray())
        {
            return false;
        }
        if (isDesign(problem))
        {
            for (JsonNode call : node)
            {
                if (!call.isArray() || !call.path(0).isTextual())
                {
                    return false;
                }
            }
            return !node.isEmpty();
        }
        List<CodeParameter> params = problem.signature().methods().getFirst().parameters();
        return node.size() == (params == null ? 0 : params.size());
    }

    /** The reference solution's raw result per test, or nulls when it can't be run. */
    private List<JsonNode> referenceOutputs(CodingProblem problem, List<ProblemTest> tests)
    {
        List<JsonNode> none = new ArrayList<>();
        tests.forEach(t -> none.add(null));
        String ref = problem.referenceSolution();
        if (ref == null || ref.isBlank())
        {
            return none;
        }
        CodeLanguage language = problem.language() == ProblemLanguage.PYTHON ? CodeLanguage.PYTHON : CodeLanguage.JAVA;
        if (!checker.check(language, ref).isEmpty())
        {
            return none;
        }
        Raw raw = execute(problem, language, ref, tests);
        return raw.compileErrors.isEmpty() ? raw.results : none;
    }

    private static String valueText(JsonNode result)
    {
        return result.get("value") == null ? "null" : result.get("value").toString();
    }

    /** What the interviewer's check found, one line per input, for the transcript. */
    public static String checkSummary(List<CaseResult> cases)
    {
        StringBuilder sb = new StringBuilder();
        for (CaseResult c : cases)
        {
            if (!sb.isEmpty())
            {
                sb.append('\n');
            }
            sb.append("- ").append(c.input()).append(" -> ");
            switch (c.status())
            {
                case PASSED -> sb.append("returned ").append(c.output())
                        .append(", the same as the reference solution (correct)");
                case WRONG_ANSWER -> sb.append("returned ").append(c.output()).append(", but the reference solution ")
                        .append("returns ").append(c.expected()).append(" (wrong)");
                case RAN -> sb.append("returned ").append(c.output()).append(" (no reference result to compare with")
                        .append(c.error() == null ? "" : "; " + c.error()).append(")");
                case ERROR -> sb.append("failed: ").append(c.error() == null ? "error"
                        : String.join(" ", c.error().lines().limit(2).toList()));
                case TIMEOUT -> sb.append("time limit exceeded");
                case NOT_RUN -> sb.append("not run (an earlier input hit the time limit)");
            }
            if (c.stdout() != null && c.status() != CaseStatus.PASSED)
            {
                sb.append("; printed: ").append(c.stdout().strip().lines().limit(3).reduce((a, b) -> a + " | " + b)
                        .orElse(""));
            }
        }
        return sb.toString();
    }

    /** What the harness printed, by test index (null where it printed nothing). */
    private record Raw(List<JsonNode> results, String fatal, List<Diagnostic> compileErrors, boolean timedOut,
            String stderr)
    {
    }

    private Raw execute(CodingProblem problem, CodeLanguage language, String source, List<ProblemTest> tests)
    {
        Path dir = null;
        try
        {
            dir = sandbox.newRunDirectory();
            write(dir, problem, language, source, tests);
            CodeSandbox.Execution exec = sandbox.run(dir, language);
            return parse(exec, tests.size());
        }
        catch (IOException e)
        {
            log.warn("Could not prepare a code run", e);
            return new Raw(List.of(), "Could not prepare the run: " + e.getMessage(), List.of(), false, "");
        }
        finally
        {
            if (dir != null)
            {
                sandbox.delete(dir);
            }
        }
    }

    private void write(Path dir, CodingProblem problem, CodeLanguage language, String source, List<ProblemTest> tests)
            throws IOException
    {
        Files.writeString(dir.resolve("spec.json"), json.writeValueAsString(spec(problem)));
        ArrayNode inputs = json.createArrayNode();
        for (ProblemTest t : tests)
        {
            inputs.add(parseJson(t.input()));
        }
        Files.writeString(dir.resolve("tests.json"), inputs.toString());
        if (language == CodeLanguage.JAVA)
        {
            Files.writeString(dir.resolve(CodeChecker.javaFileName(source)), source);
            Set<String> nodes = new LinkedHashSet<>(CodeChecker.missingNodeClasses(source));
            nodes.addAll(signatureNodes(problem));
            nodes.removeAll(CodeChecker.declaredClasses(source));
            for (String node : nodes)
            {
                Files.writeString(dir.resolve(node + ".java"), CodeChecker.nodeSource(node));
            }
            copyResource("HarnessMain.java", dir);
        }
        else
        {
            Files.writeString(dir.resolve("solution.py"), source);
            copyResource("harness_main.py", dir);
        }
        // Readable by the container's unprivileged user.
        try (var files = Files.list(dir))
        {
            files.forEach(f -> f.toFile().setReadable(true, false));
        }
        dir.toFile().setReadable(true, false);
        dir.toFile().setExecutable(true, false);
    }

    private static Set<String> signatureNodes(CodingProblem problem)
    {
        Set<String> nodes = new LinkedHashSet<>();
        for (CodeMethod m : problem.signature().methods())
        {
            List<ValueType> types = new ArrayList<>();
            types.add(m.returnType());
            if (m.parameters() != null)
            {
                m.parameters().forEach(p -> types.add(p.type()));
            }
            for (ValueType t : types)
            {
                if (t == ValueType.TREE_NODE || t == ValueType.TREE_NODE_LIST)
                {
                    nodes.add("TreeNode");
                }
                else if (t == ValueType.LIST_NODE || t == ValueType.LIST_NODE_ARRAY)
                {
                    nodes.add("ListNode");
                }
                else if (t == ValueType.GRAPH_NODE)
                {
                    nodes.add("Node");
                }
            }
        }
        return nodes;
    }

    private static void copyResource(String name, Path dir) throws IOException
    {
        try (InputStream in = CodeRunner.class.getResourceAsStream("/coderunner/" + name))
        {
            Files.copy(in, dir.resolve(name));
        }
    }

    private ObjectNode spec(CodingProblem problem)
    {
        String className = className(problem);
        ObjectNode spec = json.createObjectNode();
        spec.put("className", className);
        spec.put("design", isDesign(problem));
        ArrayNode methods = spec.putArray("methods");
        for (CodeMethod m : problem.signature().methods())
        {
            ObjectNode method = methods.addObject();
            method.put("name", m.name());
            ArrayNode params = method.putArray("params");
            if (m.parameters() != null)
            {
                for (CodeParameter p : m.parameters())
                {
                    params.add(p.type() == null ? "STRING" : p.type().name());
                }
            }
            method.put("returnType", m.returnType() == null ? "VOID" : m.returnType().name());
        }
        return spec;
    }

    private static String className(CodingProblem problem)
    {
        String name = problem.signature().className();
        return name == null || name.isBlank() ? "Solution" : name;
    }

    /** A design problem: its signature has a constructor (a method named like the class). */
    static boolean isDesign(CodingProblem problem)
    {
        String className = className(problem);
        return problem.signature().methods().stream().anyMatch(m -> className.equals(m.name()));
    }

    private Raw parse(CodeSandbox.Execution exec, int count)
    {
        List<JsonNode> results = new ArrayList<>();
        for (int i = 0; i < count; i++)
        {
            results.add(null);
        }
        String fatal = null;
        List<Diagnostic> compile = new ArrayList<>();
        for (String line : exec.stdout().split("\n"))
        {
            if (line.startsWith(RESULT))
            {
                try
                {
                    JsonNode r = json.readTree(line.substring(RESULT.length()));
                    int i = r.path("i").asInt(-1);
                    if (i >= 0 && i < count)
                    {
                        results.set(i, r);
                    }
                }
                catch (JsonProcessingException e)
                {
                    log.debug("Unreadable result line", e);
                }
            }
            else if (line.startsWith(FATAL))
            {
                fatal = line.substring(FATAL.length());
            }
            else if (line.startsWith(SYNTAX))
            {
                try
                {
                    JsonNode e = json.readTree(line.substring(SYNTAX.length()));
                    compile.add(new Diagnostic(e.path("line").asInt(1), e.path("col").asInt(1), -1, -1,
                            e.path("message").asText("invalid syntax")));
                }
                catch (JsonProcessingException e)
                {
                    compile.add(new Diagnostic(1, 1, -1, -1, "invalid syntax"));
                }
            }
            else if (line.startsWith(CodeSandbox.COMPILE_FAILED))
            {
                Matcher m = JAVAC_ERROR.matcher(exec.stderr());
                while (m.find())
                {
                    compile.add(new Diagnostic(Integer.parseInt(m.group(2)), 1, -1, -1, m.group(3)));
                }
                if (compile.isEmpty())
                {
                    compile.add(new Diagnostic(1, 1, -1, -1, shorten(exec.stderr().strip())));
                }
            }
        }
        if (fatal != null && fatal.startsWith("\""))
        {
            try
            {
                fatal = json.readValue(fatal, String.class);
            }
            catch (JsonProcessingException e)
            {
                // keep as printed
            }
        }
        return new Raw(results, fatal, compile, exec.timedOut(), exec.stderr());
    }

    private RunResult judge(CodingProblem problem, List<ProblemTest> tests, Raw raw)
    {
        if (!raw.compileErrors.isEmpty())
        {
            return RunResult.compileError(raw.compileErrors);
        }
        List<CaseResult> cases = new ArrayList<>();
        int passed = 0;
        boolean timeoutMarked = false;
        boolean anyResult = raw.results.stream().anyMatch(r -> r != null);
        for (int i = 0; i < tests.size(); i++)
        {
            ProblemTest test = tests.get(i);
            JsonNode r = raw.results.get(i);
            CaseStatus status;
            String output = null;
            String error = null;
            String stdout = null;
            Double millis = null;
            if (r == null)
            {
                if (raw.timedOut && !timeoutMarked)
                {
                    status = CaseStatus.TIMEOUT;
                    timeoutMarked = true;
                    error = "Time limit exceeded: the run was stopped (an infinite loop, or too slow for the input).";
                }
                else
                {
                    status = CaseStatus.NOT_RUN;
                }
            }
            else
            {
                stdout = r.path("stdout").asText("");
                if (r.has("ms"))
                {
                    millis = Math.round(r.path("ms").asDouble() * 100) / 100.0;
                }
                if (r.path("ok").asBoolean())
                {
                    output = r.get("value") == null ? "null" : r.get("value").toString();
                    status = passes(problem, test, r.get("value")) ? CaseStatus.PASSED : CaseStatus.WRONG_ANSWER;
                }
                else
                {
                    status = CaseStatus.ERROR;
                    error = r.path("error").asText("Error");
                }
            }
            if (status == CaseStatus.PASSED)
            {
                passed++;
            }
            cases.add(new CaseResult(i, test.hidden(), describeInput(problem, test.input()), test.expected(),
                    shorten(output), status, shorten(error), stdout == null || stdout.isEmpty() ? null : shorten(stdout),
                    millis));
        }
        if (!anyResult)
        {
            String message = raw.fatal != null ? raw.fatal
                    : raw.timedOut ? "Time limit exceeded before any test finished."
                    : "The code didn't run" + (raw.stderr.isBlank() ? "." : ": " + shorten(raw.stderr.strip()));
            return new RunResult(RunStatus.ERROR, message, List.of(), cases, 0, tests.size());
        }
        RunStatus status = passed == tests.size() ? RunStatus.PASSED : RunStatus.FAILED;
        String message = passed + " of " + tests.size() + " tests passed";
        return new RunResult(status, message, List.of(), cases, passed, tests.size());
    }

    private boolean passes(CodingProblem problem, ProblemTest test, JsonNode actual)
    {
        JsonNode expected = parseJson(test.expected());
        if (actual == null)
        {
            actual = json.nullNode();
        }
        if (isDesign(problem))
        {
            return OutputComparator.matchesCalls(expected, actual, problem.compare());
        }
        CodeMethod method = problem.signature().methods().getFirst();
        return OutputComparator.matches(expected, actual, problem.compare(), NODE_RETURNS.contains(method.returnType()));
    }

    private JsonNode parseJson(String text)
    {
        try
        {
            return json.readTree(text == null || text.isBlank() ? "null" : text);
        }
        catch (JsonProcessingException e)
        {
            // Unquoted strings and other near-JSON: compare as text.
            return json.getNodeFactory().textNode(text.strip());
        }
    }

    /** {@code nums = [2,7,11,15], target = 9}, or for a design problem {@code LRUCache(2), put(1, 1), get(1)}. */
    String describeInput(CodingProblem problem, String input)
    {
        JsonNode node = parseJson(input);
        if (!node.isArray())
        {
            return input;
        }
        List<String> parts = new ArrayList<>();
        if (isDesign(problem))
        {
            for (JsonNode call : node)
            {
                List<String> args = new ArrayList<>();
                call.path(1).forEach(a -> args.add(a.toString()));
                parts.add(call.path(0).asText() + "(" + String.join(", ", args) + ")");
            }
            return shorten(String.join(", ", parts));
        }
        List<CodeParameter> params = problem.signature().methods().getFirst().parameters();
        Map<Integer, String> names = new HashMap<>();
        if (params != null)
        {
            for (int i = 0; i < params.size(); i++)
            {
                names.put(i, params.get(i).name());
            }
        }
        for (int i = 0; i < node.size(); i++)
        {
            parts.add(names.getOrDefault(i, "arg" + (i + 1)) + " = " + node.get(i));
        }
        return shorten(String.join(", ", parts));
    }

    private static String shorten(String s)
    {
        return s == null || s.length() <= MAX_SHOWN ? s : s.substring(0, MAX_SHOWN) + "…";
    }

    /** A one-paragraph summary of a run for the interviewer (and the report). */
    public static String summary(RunResult r)
    {
        return switch (r.status())
        {
            case UNAVAILABLE -> null;
            case COMPILE_ERROR -> "Does not compile: " + r.diagnostics().stream().limit(3)
                    .map(d -> "line " + d.line() + ": " + d.message()).reduce((a, b) -> a + "; " + b).orElse("");
            case ERROR -> "Could not run: " + r.message();
            case PASSED -> "All " + r.total() + " tests passed (" + visibleHidden(r) + ").";
            case FAILED ->
            {
                StringBuilder sb = new StringBuilder(r.passed() + " of " + r.total() + " tests passed ("
                        + visibleHidden(r) + "). Failing:");
                r.cases().stream().filter(c -> c.status() != CaseStatus.PASSED).limit(4).forEach(c ->
                {
                    sb.append("\n- ").append(c.hidden() ? "hidden" : "example").append(" test ").append(c.index() + 1)
                            .append(": ").append(c.input()).append(" -> ");
                    switch (c.status())
                    {
                        case WRONG_ANSWER -> sb.append("returned ").append(c.output()).append(", expected ")
                                .append(c.expected());
                        case ERROR -> sb.append(c.error() == null ? "error" : c.error().lines().findFirst().orElse("error"));
                        case TIMEOUT -> sb.append("time limit exceeded");
                        default -> sb.append("not run (an earlier test hit the time limit)");
                    }
                });
                yield sb.toString();
            }
        };
    }

    private static String visibleHidden(RunResult r)
    {
        long hidden = r.cases().stream().filter(CaseResult::hidden).count();
        return (r.total() - hidden) + " example" + (r.total() - hidden == 1 ? "" : "s") + ", " + hidden + " hidden";
    }
}
