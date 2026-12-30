package com.mockinterviewer.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.mockinterviewer.interview.CodeLanguage;
import com.mockinterviewer.interview.DesignPhase;
import java.util.List;

/** Structured-output shapes Claude returns. The JSON schema sent to the API is derived from these records. */
public final class AiOutputs
{

    private AiOutputs()
    {
    }

    public record PanelAssignment(
            @JsonPropertyDescription("One to three sentences on why these interviewers fit this candidate and round, and why each slot went to its interviewer. Written first, before the choices.")
            String reasoning,
            @JsonPropertyDescription("True if at least one interviewer on the company's list has the background to run this round credibly (for a coding or system design round, an engineer or architect); false if none has, e.g. only HR, recruiters or delivery managers for a technical round.")
            boolean suited,
            @JsonPropertyDescription("When suited is false: one short phrase naming who this round needs, e.g. \"a software architect\". Otherwise empty.")
            String missingExpertise,
            @JsonPropertyDescription("Ids of the chosen interviewers, the lead interviewer (who asks the introduction) first. Exactly as many as the format requires, each from the company's list, no repeats.")
            List<Long> panel,
            @JsonPropertyDescription("For each slot in order, the id of the panel interviewer who asks it. Exactly one entry per slot, each id from the chosen panel.")
            List<Long> slotInterviewerIds)
    {
    }

    public record PlannedQuestion(
            @JsonPropertyDescription("A short topic label for this question, 2-6 words, e.g. \"Introduction\" or \"System design: rate limiter\".")
            String topic,
            @JsonPropertyDescription("The question exactly as the designated interviewer would say it aloud.")
            String question,
            @JsonPropertyDescription("True when the candidate should sketch their answer on the shared whiteboard (system design, architecture, data flow, data models), and the question then asks them to. False for questions answered by talking.")
            boolean whiteboard,
            @JsonPropertyDescription("JAVA, PYTHON or SQL when the candidate should write code or a query in the shared code editor, and the question then asks them to; NONE otherwise. Never together with whiteboard.")
            CodeEditor code,
            @JsonPropertyDescription("1-3 categories this question tests, the main one first, each copied exactly from the category list in the task. Add a second or third only when the question really tests it. Empty for the introduction.")
            List<String> categories)
    {

        public PlannedQuestion(String topic, String question, boolean whiteboard, CodeEditor code)
        {
            this(topic, question, whiteboard, code, List.of());
        }

        public PlannedQuestion(String topic, String question)
        {
            this(topic, question, false);
        }

        public PlannedQuestion(String topic, String question, boolean whiteboard)
        {
            this(topic, question, whiteboard, CodeEditor.NONE);
        }
    }

    /** Whether the candidate answers in the code editor, and in which language. */
    public enum CodeEditor
    {
        NONE,
        JAVA,
        PYTHON,
        SQL;

        /** The language, or null for NONE (or a missing value). */
        public static CodeLanguage language(CodeEditor choice)
        {
            return choice == null || choice == NONE ? null : CodeLanguage.valueOf(choice.name());
        }
    }

    public record InterviewPlan(
            @JsonPropertyDescription("One entry per slot, in slot order. Exactly as many entries as there are slots.")
            List<PlannedQuestion> questions)
    {
    }

    /** Older coding rounds: their spoken problems written up in full, one per question, in order. */
    public record ProblemSet(
            @JsonPropertyDescription("One entry per problem listed, in the same order.")
            List<CodingProblem> problems)
    {
    }

    public record CodingProblem(
            @JsonPropertyDescription("A short label naming the problem's main technique, 2-6 words, e.g. \"Sliding window\" or \"Trees: BFS\".")
            String topic,
            @JsonPropertyDescription("The problem's title, 2-6 words, e.g. \"Longest Substring Without Repeats\".")
            String title,
            @JsonPropertyDescription("What the interviewer says aloud to pose the problem: two to four natural, conversational sentences giving the gist of the task and asking the candidate to read the full statement and examples on screen, talk through their approach, then code it. No example inputs or outputs, no constraints, no signatures.")
            String spokenPrompt,
            @JsonPropertyDescription("The full problem statement as shown on screen, sufficient on its own to solve the problem: what is given, what to return or do, and any rules or definitions. Plain text paragraphs separated by blank lines; wrap identifiers, values and short expressions in `backticks`. No examples or constraints here (they have their own fields), no markdown headings or bullets, and no hint at the technique or solution.")
            String statement,
            @JsonPropertyDescription("Two or three worked examples, the first simple, a later one covering an edge or tricky case.")
            List<ProblemExample> examples,
            @JsonPropertyDescription("The constraints that set the expected complexity (input sizes, value ranges, guarantees), one per entry, e.g. \"1 <= nums.length <= 10^5\".")
            List<String> constraints,
            @JsonPropertyDescription("The class and method(s) the candidate implements; the code editor starts with them already written.")
            CodeSignature signature,
            @JsonPropertyDescription("JAVA or PYTHON: the language the candidate solves it in.")
            ProblemLanguage language,
            @JsonPropertyDescription("The test cases the candidate's code is run against: first one per example, in the same order, with hidden false; then six to ten hidden ones (hidden true) covering edge cases (smallest inputs, duplicates, negatives, empty results, skewed trees...) and a few larger inputs of up to about 50 elements.")
            List<ProblemTest> tests,
            @JsonPropertyDescription("How a returned value is compared with the expected one: EXACT; ANY_ORDER when the statement says the returned list may be in any order; ANY_ORDER_DEEP when the order inside its inner lists does not matter either (e.g. groups or triplets); FLOAT for decimals compared to within 1e-5; ROUND_TRIP for a class of two methods that convert a value and back (encode/decode, serialize/deserialize), where each test gives the first method's arguments, the second method gets the first one's result and the expected value is what it must return (usually the input), so any encoding passes; NEW_NODES compares exactly and also fails a result that reuses any node of the input (copying a graph, list or tree).")
            CompareMode compare,
            @JsonPropertyDescription("A correct, efficient solution in the problem's language: the complete class from the signature (no main method, no node class definitions: the platform defines TreeNode, ListNode and Node). It is run against the tests to check their expected outputs and is never shown to the candidate.")
            String referenceSolution)
    {

        /** The problem as the candidate may see it: no reference solution and no hidden tests. */
        public CodingProblem forCandidate()
        {
            return new CodingProblem(topic, title, spokenPrompt, statement, examples, constraints, signature, language,
                    tests == null ? null : tests.stream().filter(t -> !t.hidden()).toList(), compare, null);
        }

        /** This problem with other tests, comparison and reference solution. */
        public CodingProblem withTests(List<ProblemTest> tests, CompareMode compare, String referenceSolution)
        {
            return new CodingProblem(topic, title, spokenPrompt, statement, examples, constraints, signature, language,
                    tests, compare, referenceSolution);
        }

        public boolean hasTests()
        {
            return tests != null && !tests.isEmpty() && signature != null && signature.methods() != null
                    && !signature.methods().isEmpty();
        }
    }

    public record ProblemTest(
            @JsonPropertyDescription("""
                    The input as a JSON array. A function problem: the arguments in parameter order, e.g. [[2,7,11,15],9]; \
                    trees as level-order arrays with null for missing children, linked lists as arrays, chars as \
                    one-character strings; a TREE_NODE parameter that names a node inside an earlier tree argument (such as \
                    p and q in lowest common ancestor) is that node's value. A design problem: the calls in order, each \
                    [methodName, [arguments]], the constructor first, e.g. [["LRUCache",[2]],["put",[1,1]],["get",[1]]].""")
            String input,
            @JsonPropertyDescription("""
                    The expected result as JSON. A function problem: the return value, e.g. [0,1], 3, true or "abc"; for a \
                    VOID method the first argument after the call (it is modified in place); a returned tree node as the \
                    level-order array of its subtree. A design problem: a JSON array with one entry per call, null for the \
                    constructor and void methods, e.g. [null,null,1].""")
            String expected,
            @JsonPropertyDescription("False for the tests matching the examples (shown to the candidate), true for the rest.")
            boolean hidden)
    {
    }

    public enum CompareMode
    {
        EXACT,
        ANY_ORDER,
        ANY_ORDER_DEEP,
        FLOAT,
        /** Calls the first method with the test's arguments and the second with its result, compared exactly. */
        ROUND_TRIP,
        /** Compared exactly; a result that reuses any node of the input fails (copy problems). */
        NEW_NODES
    }

    /** Tests for problems written before problems had them, one entry per problem listed, in order. */
    public record ProblemTestSet(
            @JsonPropertyDescription("One entry per problem listed, in the same order.")
            List<ProblemTests> problems)
    {
    }

    public record ProblemTests(
            @JsonPropertyDescription("As for a coding problem's tests: first one per example, in order, hidden false; then six to ten hidden ones.")
            List<ProblemTest> tests,
            @JsonPropertyDescription("EXACT, ANY_ORDER, ANY_ORDER_DEEP, FLOAT, ROUND_TRIP or NEW_NODES, as for a coding problem.")
            CompareMode compare,
            @JsonPropertyDescription("A correct, efficient solution in the problem's language: the complete class from the signature, no main method and no node class definitions.")
            String referenceSolution)
    {
    }

    public record ProblemExample(
            @JsonPropertyDescription("The input as parameter assignments using the signature's parameter names, e.g. \"nums = [2,7,11,15], target = 9\" or \"root = [3,9,20,null,null,15,7]\" (trees in level order with null for missing children).")
            String input,
            @JsonPropertyDescription("The expected output, e.g. \"[0,1]\" or \"3\".")
            String output,
            @JsonPropertyDescription("One or two sentences on why this is the output; an empty string when it is obvious.")
            String explanation,
            @JsonPropertyDescription("A picture of this example's input when one helps (trees, linked lists, graphs, grids, heights drawn as bars, arrays with positions that matter); kind NONE otherwise.")
            Diagram diagram)
    {
    }

    /** A diagram described as data; the browser draws it, so no image is generated. */
    public record Diagram(
            @JsonPropertyDescription("What to draw, or NONE.")
            DiagramKind kind,
            @JsonPropertyDescription("""
                    The diagram as JSON, by kind (an empty string for NONE); every mark is optional: \
                    BINARY_TREE: level-order array with null for missing children, e.g. [3,9,20,null,null,15,7], or \
                    {"values":[3,9,20,null,null,15,7],"highlight":[0,2],"labels":[[2,"p"]],"path":true} with highlight and labels \
                    by position in that array; path true draws the edges between highlighted nodes in red (a root-to-leaf path). \
                    LINKED_LIST: {"values":[3,2,0,-4],"cycleTo":1,"highlight":[1]}, cycleTo the index the tail links back to or -1. \
                    ARRAY: {"values":[2,7,11,15],"highlight":[0,1],"pointers":[[0,"i"],[3,"j"]],"ranges":[[1,2,"window"]]}, \
                    pointers name indexes, ranges bracket subarrays. \
                    GRID: {"cells":[["1","1","0"],["0","1","0"]],"highlight":[[0,0]],"fills":{"1":"GREEN","0":"BLUE"},\
                    "path":[[0,0],[0,1],[1,1]],"boxes":3}: highlight [row,col] pairs, fills colour cells by value (YELLOW, \
                    GREEN, BLUE, GREY, DARK, RED, ORANGE, PURPLE), path cells in visiting order drawn as one arrow, boxes a heavy \
                    line every n cells (3 for sudoku). \
                    BARS: an array of heights drawn as bars standing side by side (elevation maps, histograms, heights of \
                    lines, prices), never as ARRAY: {"values":[0,1,0,2,1,0,1,3],"highlight":[],"fill":"WATER","labels":[[1,"buy"]]}; \
                    highlight the bar indexes to emphasise; fill NONE, WATER (the rain trapped between the bars, which the browser \
                    computes), CONTAINER (water between the first and last highlighted bars up to the lower of the two) or RECTANGLE \
                    (outlines the rectangle spanning the first to last highlighted bar, as high as the lowest bar in that range). \
                    GRAPH: {"nodes":["0","1","2"],"edges":[["0","1"],["1","2","5"]],"directed":false,"highlight":["2"],\
                    "colors":{"0":"GREEN"},"highlightEdges":[["1","2"]],"layout":"LAYERS"}, an optional third edge entry being its \
                    weight; layout LAYERS draws a directed acyclic graph left to right. \
                    INTERVALS: {"intervals":[[1,3],[2,6]],"highlight":[1],"labels":["A","B"]} on a number line (overlapping ones get separate lanes), or \
                    {"rows":[{"label":"A","intervals":[[0,2],[5,10]]}]} for lists of intervals, one lane per list. \
                    POINTS: {"points":[[1,3],[-2,2]],"highlight":[1],"edges":[[0,1]],"labels":["A","B"]} on a plane, or \
                    [[2],[5]] single coordinates on a number line. \
                    TRIANGLE: {"rows":[[2],[3,4],[6,5,7]],"highlight":[[0,0]]}. \
                    NARY_TREE: {"root":{"label":"","children":[{"label":"a","mark":true,"note":"3","children":[]}]}} (tries, \
                    hierarchies; mark fills a node). \
                    Any kind may instead be {"panels":[{"caption":"Before",...},{"caption":"After",...}],"arrow":true}: \
                    several drawings of that kind (a panel may set its own "kind"), with an arrow between them for before -> after; \
                    a tree panel gives its array as "values".""")
            String data)
    {
    }

    public enum DiagramKind
    {
        NONE,
        BINARY_TREE,
        LINKED_LIST,
        ARRAY,
        GRID,
        GRAPH,
        BARS,
        INTERVALS,
        POINTS,
        TRIANGLE,
        NARY_TREE
    }

    public record CodeSignature(
            @JsonPropertyDescription("The class to implement: \"Solution\" for a function problem, or the class's name for a design problem such as \"LRUCache\".")
            String className,
            @JsonPropertyDescription("The methods to implement, in order. For a design problem the constructor comes first, named exactly like the class, with returnType VOID.")
            List<CodeMethod> methods)
    {
    }

    public record CodeMethod(
            @JsonPropertyDescription("The method name in camelCase, e.g. \"twoSum\".")
            String name,
            List<CodeParameter> parameters,
            @JsonPropertyDescription("The return type; VOID when the method returns nothing (e.g. modifies its input in place).")
            ValueType returnType)
    {
    }

    public record CodeParameter(
            @JsonPropertyDescription("The parameter name in camelCase, matching the examples' input, e.g. \"nums\".")
            String name,
            ValueType type)
    {
    }

    /** The types a signature may use; the browser writes them out in Java or Python and adds node class definitions. */
    public enum ValueType
    {
        VOID,
        INT,
        LONG,
        DOUBLE,
        BOOLEAN,
        CHAR,
        STRING,
        INT_ARRAY,
        LONG_ARRAY,
        DOUBLE_ARRAY,
        BOOLEAN_ARRAY,
        CHAR_ARRAY,
        STRING_ARRAY,
        INT_MATRIX,
        CHAR_MATRIX,
        STRING_MATRIX,
        INT_LIST,
        STRING_LIST,
        INT_LIST_LIST,
        STRING_LIST_LIST,
        TREE_NODE,
        LIST_NODE,
        GRAPH_NODE,
        TREE_NODE_LIST,
        LIST_NODE_ARRAY
    }

    public enum ProblemLanguage
    {
        JAVA,
        PYTHON
    }

    public enum NextAction
    {
        FOLLOW_UP,
        NEXT_QUESTION,
        END
    }

    public record TurnDecision(
            @JsonPropertyDescription("Score for the candidate's latest answer, 0 (no answer) to 10 (exceptional).")
            int score,
            @JsonPropertyDescription("1-3 sentences of feedback on the latest answer, addressed to the candidate.")
            String feedback,
            @JsonPropertyDescription("What happens next. Must be one of the actions listed as allowed.")
            NextAction nextAction,
            @JsonPropertyDescription("System design rounds only (false otherwise): true when your FOLLOW_UP moves the problem on to the next phase, and nextQuestion then opens that phase. Decide this before writing the follow-up.")
            boolean advancePhase,
            @JsonPropertyDescription("The follow-up question as the interviewer would say it when nextAction is FOLLOW_UP; otherwise an empty string (the next planned question is asked as written).")
            String nextQuestion,
            @JsonPropertyDescription("FOLLOW_UP only: true when the follow-up asks the candidate to draw on the whiteboard or change their existing drawing. Otherwise false.")
            boolean whiteboard,
            @JsonPropertyDescription("FOLLOW_UP only: JAVA, PYTHON or SQL when the follow-up asks the candidate to write or change code in the code editor; NONE otherwise. Never together with whiteboard.")
            CodeEditor code)
    {

        public TurnDecision(int score, String feedback, NextAction nextAction, String nextQuestion)
        {
            this(score, feedback, nextAction, nextQuestion, false);
        }

        public TurnDecision(int score, String feedback, NextAction nextAction, String nextQuestion,
                boolean whiteboard)
        {
            this(score, feedback, nextAction, nextQuestion, whiteboard, CodeEditor.NONE);
        }

        public TurnDecision(int score, String feedback, NextAction nextAction, String nextQuestion,
                boolean whiteboard, CodeEditor code)
        {
            this(score, feedback, nextAction, false, nextQuestion, whiteboard, code);
        }

        /** A system design follow-up: {@code advancePhase} moves the problem to its next phase. */
        public static TurnDecision design(int score, String feedback, NextAction nextAction, boolean advancePhase,
                String nextQuestion)
        {
            return new TurnDecision(score, feedback, nextAction, advancePhase, nextQuestion, false, CodeEditor.NONE);
        }
    }

    public record StudyTopic(
            @JsonPropertyDescription("A specific concept or skill to study, 2-8 words, e.g. \"Consistent hashing\" or \"STAR method for behavioural answers\".")
            String topic,
            @JsonPropertyDescription("One sentence on why: the gap in the candidate's answer it fixes, or what it would have added.")
            String reason)
    {
    }

    public record StudyGuide(
            @JsonPropertyDescription("A strong answer to the question, written in the first person as the candidate would say it aloud in the interview.")
            String modelAnswer,
            @JsonPropertyDescription("3-6 topics to read up on, most important first.")
            List<StudyTopic> studyTopics)
    {
    }

    public record QuestionScore(
            @JsonPropertyDescription("The question's number in the transcript: N for \"Question N\".")
            int question,
            @JsonPropertyDescription("How well the candidate answered this question overall, 0 (no real answer) to 10 (exceptional), judging the main answer and its follow-ups together as one discussion.")
            int score,
            @JsonPropertyDescription("1-2 sentences, addressed to the candidate, on why the question got this overall score.")
            String feedback)
    {
    }

    public record FinalEvaluation(
            @JsonPropertyDescription("One overall score per question the candidate answered, in transcript order. The interview's total score is computed from these.")
            List<QuestionScore> questionScores,
            @JsonPropertyDescription("3-5 sentence hiring-committee style summary of the candidate's performance.")
            String summary,
            @JsonPropertyDescription("2-4 specific strengths shown in the interview.")
            List<String> strengths,
            @JsonPropertyDescription("2-4 specific, actionable areas to improve.")
            List<String> improvements,
            @JsonPropertyDescription("System design rounds only: one entry per phase (SCOPE, HIGH_LEVEL, DEEP_DIVE, WRAP_UP), in that order, across the round's problems. An empty list for other rounds.")
            List<PhaseScore> phaseScores,
            @JsonPropertyDescription("System design rounds only: the red flags the candidate showed, each one sentence naming the flag and where it showed (e.g. \"Jumped into the design before asking about scale\"), worst first; an empty list when there were none, and for other rounds.")
            List<String> redFlags)
    {

        public FinalEvaluation(List<QuestionScore> questionScores, String summary, List<String> strengths,
                List<String> improvements)
        {
            this(questionScores, summary, strengths, improvements, List.of(), List.of());
        }
    }

    public record PhaseScore(
            @JsonPropertyDescription("The phase.")
            DesignPhase phase,
            @JsonPropertyDescription("How well the candidate did in this phase, 0-10; -1 when they never reached it.")
            int score,
            @JsonPropertyDescription("1-2 sentences, addressed to the candidate, on why.")
            String feedback)
    {
    }

    public record ResumeTranscript(
            @JsonPropertyDescription("True when the document is a resume or CV; false for anything else (a cover letter, a job posting, an empty or unreadable file).")
            boolean resume,
            @JsonPropertyDescription("The whole resume as plain text, transcribed faithfully in its own order; empty when resume is false.")
            String text)
    {
    }

    public record SpeechTerms(
            @JsonPropertyDescription("The companies the candidate worked at, most recent first, each spelled exactly as in the resume; at most 5.")
            List<String> employers,
            @JsonPropertyDescription("The other names and terms, most distinctive first, each spelled exactly as in the resume; at most 40.")
            List<String> terms)
    {
    }
}
