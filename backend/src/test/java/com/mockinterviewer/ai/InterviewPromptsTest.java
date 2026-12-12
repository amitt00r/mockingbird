package com.mockinterviewer.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.RoundType;
import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.interview.CodeLanguage;
import com.mockinterviewer.interview.TurnCode;
import com.mockinterviewer.interview.TurnWhiteboard;
import com.mockinterviewer.interviewer.Interviewer;
import java.util.List;
import org.junit.jupiter.api.Test;

class InterviewPromptsTest
{

    private final Company company = new Company("Acme", "Tech", "", "", null);
    private final Interviewer priya = new Interviewer("Priya", "Staff Engineer", 12, "Java", "", null, company);

    @Test
    void planNamesEachSlotsTopicAndKeepsQuestionsOnIt()
    {
        String task = InterviewPrompts.planTask(
                List.of(new PlanSlot(priya, null), new PlanSlot(priya, "Apache Kafka"), new PlanSlot(priya, "Redis")),
                InterviewMode.ONE_ON_ONE, "an elevator pitch");

        assertThat(task).contains("2. Priya (Staff Engineer, 12 years of experience) - topic: Apache Kafka")
                .contains("3. Priya (Staff Engineer, 12 years of experience) - topic: Redis")
                .contains("squarely about its slot's topic")
                .doesNotContain("Cover a different area each time");
    }

    @Test
    void panelTaskListsTheWholeCompanyByIdAndEachSlotsTopic()
    {
        org.springframework.test.util.ReflectionTestUtils.setField(priya, "id", 7L);
        String task = InterviewPrompts.panelTask(List.of(priya), InterviewMode.PANEL, 2, 2,
                List.of("Apache Kafka", "Redis"));

        assertThat(task).contains("Choose exactly 2 interviewers")
                .contains("- id 7: Priya (Staff Engineer, 12 years of experience)")
                .contains("  Expertise: Java")
                .contains("1. the candidate's introduction")
                .contains("2. main question - topic: Apache Kafka")
                .contains("3. main question - topic: Redis")
                .contains("Every panelist asks at least one main question");
    }

    @Test
    void planWithoutTopicsLetsClaudeChooseTheAreas()
    {
        String task = InterviewPrompts.planTask(List.of(new PlanSlot(priya, null), new PlanSlot(priya, null)),
                InterviewMode.ONE_ON_ONE, "an elevator pitch");

        assertThat(task).contains("Cover a different area each time").doesNotContain("topic:")
                .contains("1-3 categories from the list below")
                .contains("- Databases: SQL & Query Optimisation, Database Design & Normalisation, Indexing")
                .contains("Slot 1 has no categories");
    }

    @Test
    void planWithoutIntroductionMakesEverySlotAMainQuestion()
    {
        String task = InterviewPrompts.planTask(List.of(new PlanSlot(priya, null), new PlanSlot(priya, null)),
                InterviewMode.ONE_ON_ONE, null);

        assertThat(task).contains("There is no introduction").contains("Every slot is one main question")
                .doesNotContain("the candidate's introduction").doesNotContain("always for slot 1");
        assertThat(InterviewPrompts.panelTask(List.of(priya), InterviewMode.ONE_ON_ONE, 1, 2, false, List.of()))
                .contains("1. main question").contains("2. main question").doesNotContain("introduction\n");
    }

    @Test
    void codingRoundPlansDsaProblemsInTheCodeEditor()
    {
        String task = InterviewPrompts.catalogProblemsTask(List.of(
                new InterviewAi.CatalogRequest("Two Sum", "EASY", List.of("Hashing", "Arrays"), "FUNCTION"),
                new InterviewAi.CatalogRequest("LRU Cache", "MEDIUM", List.of("Design"), "DESIGN")));

        // Written once and reused: own words, language-neutral, and nothing tied to one interview.
        assertThat(task).contains("1. \"Two Sum\" (EASY, one function; concepts: Hashing, Arrays)")
                .contains("2. \"LRU Cache\" (MEDIUM, design a class; concepts: Design)")
                .contains("in your own words").contains("never reproduce any website's text")
                .contains("never language-specific types").contains("No greeting, no names")
                .contains("Never read out examples").contains("referenceSolution");
        assertThat(InterviewPrompts.CATALOG_SYSTEM).contains("reused in many interviews");

        Interview interview = interview();
        interview.defineFormat(com.mockinterviewer.interview.RoundType.CODING, 2, false);
        assertThat(InterviewPrompts.setup(interview, interview.mainQuestions(), 3))
                .contains("coding round (data structures and algorithms), no introduction: 2 coding problems, with "
                        + "as many follow-up questions per problem as the discussion needs.");
        assertThat(InterviewPrompts.turnRules(RoundType.CODING)).contains("no fixed number of follow-ups")
                .contains("time and space complexity").contains("Move on from a problem only once it is done")
                .contains("never give the solution away").contains("Only when they are stuck")
                .contains("never for style nitpicks");
        assertThat(InterviewPrompts.setup(interview, interview.mainQuestions(), 3))
                .contains("Never give the solution away").contains("Hint only when the candidate is stuck")
                .contains("Do not nitpick a passing solution");
        assertThat(InterviewPrompts.finalTask(interview))
                .contains("one overall score, 0-10").contains("Take off for a hint only when the candidate was stuck");
    }

    @Test
    void aCodingProblemIsDescribedInFullForClaude()
    {
        var problem = new AiOutputs.CodingProblem("Trees", "Max Depth", "Find the depth.",
                "Given the `root` of a binary tree, return its maximum depth.",
                List.of(new AiOutputs.ProblemExample("root = [3,9,20,null,null,15,7]", "3", "",
                        new AiOutputs.Diagram(AiOutputs.DiagramKind.BINARY_TREE, "[3,9,20,null,null,15,7]"))),
                List.of("0 <= n <= 10^4"),
                new AiOutputs.CodeSignature("Solution", List.of(new AiOutputs.CodeMethod("maxDepth",
                        List.of(new AiOutputs.CodeParameter("root", AiOutputs.ValueType.TREE_NODE)),
                        AiOutputs.ValueType.INT))),
                AiOutputs.ProblemLanguage.JAVA,
                List.of(new AiOutputs.ProblemTest("[[3,9,20,null,null,15,7]]", "3", false),
                        new AiOutputs.ProblemTest("[[1,2]]", "2", true)),
                AiOutputs.CompareMode.EXACT, "class Solution { int secretReference() { return 42; } }");

        assertThat(InterviewPrompts.problemText(problem)).doesNotContain("secretReference").doesNotContain("[[1,2]]");
        assertThat(InterviewPrompts.problemText(problem))
                .startsWith("<problem title=\"Max Depth\">\nGiven the `root`")
                .contains("Example 1:\nInput: root = [3,9,20,null,null,15,7]\nOutput: 3\n")
                .contains("(Drawn as a binary tree: [3,9,20,null,null,15,7])")
                .contains("Constraints:\n- 0 <= n <= 10^4")
                .contains("To implement: class Solution with maxDepth(root: TREE_NODE) -> INT")
                .endsWith("</problem>");
    }

    @Test
    void setupWrapsTheRoundInTagsAndOnlyRestrictsWhenThereAreTopics()
    {
        Interview interview = interview();
        interview.defineRound("Round 2", "Trade-offs only.", List.of("Apache Kafka", "Redis"));
        assertThat(InterviewPrompts.setup(interview, 5, 2))
                .contains("<round>\nRound: Round 2\nBrief: Trade-offs only.\nFocus topics: Apache Kafka; Redis\n</round>")
                .contains("restricted to its focus topics");

        interview.defineRound("Round 2", null, List.of());
        assertThat(InterviewPrompts.setup(interview, 5, 2))
                .contains("<round>\nRound: Round 2\n</round>")
                .contains("Shape the main questions around this round.");

        interview.defineRound(null, null, List.of());
        assertThat(InterviewPrompts.setup(interview, 5, 2)).doesNotContain("<round>");
    }

    @Test
    void transcriptShowsOnlyTheLatestDrawingOfEachQuestion()
    {
        Interview interview = interview();
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var design = interview.plan(priya, "System design", "Design a URL shortener on the whiteboard.", true);
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        var main = interview.ask(design);
        main.recordAnswer("Here is v1.", 60, new TurnWhiteboard(new byte[] {1}, null, "Boxes: API"));
        var followUp = interview.askFollowUp(priya, "Add a cache?", true);
        TurnWhiteboard v2 = new TurnWhiteboard(new byte[] {2}, null, "Boxes: API, Cache\nArrows: API -> Cache");
        followUp.recordAnswer("Added Redis.", 30, v2);

        List<InterviewPrompts.Part> parts = InterviewPrompts.transcriptParts(interview.getTurns());

        assertThat(parts).filteredOn(p -> p instanceof InterviewPrompts.Image).singleElement()
                .isEqualTo(new InterviewPrompts.Image(v2));
        String text = InterviewPrompts.transcript(interview.getTurns());
        assertThat(text).contains("(The interviewer asked the candidate to use the whiteboard.)")
                .contains("its latest version is shown further on")
                .contains("<whiteboard_outline>\nBoxes: API, Cache\nArrows: API -> Cache\n</whiteboard_outline>")
                .doesNotContain("Boxes: API\n");
    }

    /** Turn calls keep every board where it was sent, so a new one is added at the end instead of moved there. */
    @Test
    void transcriptCanKeepEveryBoardWithItsAnswer()
    {
        Interview interview = interview();
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var design = interview.plan(priya, "System design", "Design a URL shortener on the whiteboard.", true);
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        TurnWhiteboard v1 = new TurnWhiteboard(new byte[] {1}, null, "Boxes: API");
        interview.ask(design).recordAnswer("Here is v1.", 60, v1);
        interview.askFollowUp(priya, "Add a cache?", true);
        TurnWhiteboard v2 = new TurnWhiteboard(new byte[] {2}, null, "Boxes: API, Cache");
        interview.getTurns().getLast().recordAnswer("Added Redis.", 30, v2);

        List<InterviewPrompts.Part> parts = InterviewPrompts.transcriptParts(interview.getTurns(), true, true);

        assertThat(parts).filteredOn(p -> p instanceof InterviewPrompts.Image)
                .containsExactly(new InterviewPrompts.Image(v1), new InterviewPrompts.Image(v2));
        String text = parts.stream().filter(p -> p instanceof InterviewPrompts.Text)
                .map(p -> ((InterviewPrompts.Text) p).text()).reduce("", String::concat);
        assertThat(text).contains("<whiteboard_outline>\nBoxes: API\n</whiteboard_outline>")
                .contains("<whiteboard_outline>\nBoxes: API, Cache\n</whiteboard_outline>")
                .doesNotContain("its latest version is shown further on");
        assertThat(InterviewPrompts.turnRules(RoundType.STANDARD))
                .contains("the latest one is the current board");
    }

    @Test
    void transcriptShowsOnlyTheLatestCodeOfEachQuestion()
    {
        Interview interview = interview();
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var coding = interview.plan(priya, "Coding", "Write a function that reverses a list.", false,
                CodeLanguage.JAVA);
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        interview.ask(coding).recordAnswer("Here.", 60, null, new TurnCode(CodeLanguage.JAVA, "// version one"));
        var followUp = interview.askFollowUp(priya, "Do it in place?", false, CodeLanguage.JAVA);
        TurnCode second = new TurnCode(CodeLanguage.JAVA, "// version two");
        second.recordTests(1, 3, "1 of 3 tests passed (1 example, 2 hidden). Failing:\n- hidden test 2: n = 0 -> returned 1, expected 0");
        followUp.recordAnswer("Swapped ends.", 30, null, second);

        String text = InterviewPrompts.transcript(interview.getTurns());
        assertThat(text).contains("// version two\n</candidate_code>\nRunning this code against the problem's tests "
                + "(examples and hidden tests):\n<test_results>\n1 of 3 tests passed").contains("expected 0\n</test_results>");

        assertThat(text).contains("(The interviewer asked the candidate to write Java in the code editor.)")
                .contains("<candidate_code language=\"Java\">\n// version two\n</candidate_code>")
                .contains("its latest version is shown further on")
                .doesNotContain("version one");
    }

    @Test
    void aCodingTurnJudgesFromTheTestResultsAlone()
    {
        assertThat(InterviewPrompts.turnRules(RoundType.CODING))
                .contains("Never tell the candidate their code fails").doesNotContain("checkInputs");
    }

    @Test
    void systemDesignRoundRunsFourPhasesFromAHiddenBrief()
    {
        Interview interview = interview();
        interview.defineFormat(RoundType.SYSTEM_DESIGN, 1, false);
        String setup = InterviewPrompts.setup(interview, interview.mainQuestions(), 3);
        assertThat(setup).contains("system design round, no introduction: 1 design problem, each run through four phases")
                .contains("1. Scope (about 9 minutes)").contains("2. High-level design (about 17 minutes)")
                .contains("3. Deep dive (about 27 minutes)").contains("4. Wrap-up (about 7 minutes)")
                .contains("<design_brief>").contains("the candidate never sees it")
                .contains("Back-of-the-envelope estimates are approximations").contains("use the time left");

        DesignProblem design = new DesignProblem("url-shortener", "URL Shortener", List.of("tinyurl"), "Short links.", "Let's design a URL shortener.",
                List.of("Caching"), List.of("google"), List.of("Create short links"), List.of("Analytics"),
                List.of("100 million new links per day"), List.of("Redirects under 50 ms"), List.of("Cache"),
                List.of("Code generation: base62"), List.of("No collision handling"));
        com.mockinterviewer.interview.InterviewQuestion q = interview.plan(priya, "High-Level System Design",
                "Let's design a URL shortener.");
        org.springframework.test.util.ReflectionTestUtils.setField(q, "design", design);
        interview.ask(q);
        interview.getTurns().getFirst().recordAnswer("How many links a day?", 30, null);
        interview.askDesignFollowUp(priya, "Sketch it.", true, DesignPhase.HIGH_LEVEL);

        String transcript = InterviewPrompts.transcript(interview.getTurns(), false);
        assertThat(transcript).contains("(Phase: Scope.)")
                .contains("<design_brief title=\"URL Shortener\">")
                .contains("Scale (give these numbers when asked):\n- 100 million new links per day")
                .contains("Worth a deep dive:\n- Code generation: base62")
                .contains("Follow-up to question 1 (phase: High-level design)")
                .doesNotContain("asked the candidate to use the whiteboard");
        assertThat(InterviewPrompts.questionText(q)).contains("Common mistakes:\n- No collision handling");

        String onTime = InterviewPrompts.turnTask(priya, true, false, RoundType.SYSTEM_DESIGN,
                new InterviewAi.PhaseStatus(DesignPhase.SCOPE, 240));
        assertThat(onTime).contains("phase 1 of 4, Scope").contains("about 4 minutes of its 9-minute share")
                .contains("set advancePhase to true once it has done its job")
                .contains("Allowed now: FOLLOW_UP, asked by Priya").contains("; END.")
                .doesNotContain("the candidate drives");
        assertThat(InterviewPrompts.turnRules(RoundType.SYSTEM_DESIGN))
                .contains("where the design problem stands")
                .contains("never on exact arithmetic").contains("never hand over the design").contains("Never set code.")
                .contains("the candidate drives, and you follow").contains("Give a hint only when they are stuck")
                .contains("Finish a design problem (NEXT_QUESTION or END) only from the wrap-up phase")
                .doesNotContain("sketch it on the whiteboard");
        assertThat(InterviewPrompts.turnTask(priya, true, false, RoundType.SYSTEM_DESIGN,
                new InterviewAi.PhaseStatus(DesignPhase.HIGH_LEVEL, 18 * 60)))
                .contains("This phase is over its time: set advancePhase to true and move on to Deep dive now");
        assertThat(InterviewPrompts.turnTask(priya, true, false, RoundType.SYSTEM_DESIGN,
                new InterviewAi.PhaseStatus(DesignPhase.WRAP_UP, 8 * 60))).contains("Time is up: finish the problem now");

        assertThat(InterviewPrompts.finalTask(interview)).contains("Fill phaseScores with one entry per phase")
                .contains("redFlags");
        // Other rounds say nothing about phases.
        assertThat(InterviewPrompts.turnTask(priya, true, true)).doesNotContain("advancePhase");
        assertThat(InterviewPrompts.turnRules(RoundType.STANDARD)).doesNotContain("advancePhase")
                .doesNotContain("design problem");
    }

    private Interview interview()
    {
        return new Interview("Alex", null, null, company, InterviewMode.ONE_ON_ONE, List.of(priya), "cv.txt",
                "text/plain", new byte[0]);
    }
}
