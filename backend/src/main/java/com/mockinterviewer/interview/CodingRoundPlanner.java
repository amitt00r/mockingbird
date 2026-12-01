package com.mockinterviewer.interview;

import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.interviewer.Interviewer;
import com.mockinterviewer.problem.Difficulty;
import com.mockinterviewer.problem.ProblemService;
import com.mockinterviewer.problem.ProblemService.PickedProblem;
import com.mockinterviewer.problem.ProblemService.SlotRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link RoundType#CODING}: a coding round's plan, without a planning call: the problems are picked from the catalog in code
 * ({@link ProblemService#pick}: none the candidate solved well in the last 3 months or saw in the last week),
 * and what the interviewers say around them comes from {@link CodingScript}. The only AI call is writing up
 * picked problems the catalog has no write-up for yet. The first problem is medium, later ones medium or hard;
 * the candidate codes in the language of the role (else the one they used last, else Java).
 */
@Component
@RequiredArgsConstructor
class CodingRoundPlanner implements RoundPlanner
{

    public static final Pattern JAVA_WORD = Pattern.compile("\\bjava\\b");

    private final ProblemService problems;

    @Override
    public void plan(Interview interview, List<PlanSlot> slots, boolean introduction, List<String> requestedProblems)
    {
        int intro = introduction ? 1 : 0;
        List<PlanSlot> codingSlots = slots.subList(intro, slots.size());
        List<SlotRequest> requests = new ArrayList<>();
        for (int i = 0; i < codingSlots.size(); i++)
        {
            requests.add(new SlotRequest(codingSlots.get(i).topic(),
                    i == 0 ? Set.of(Difficulty.MEDIUM) : Set.of(Difficulty.MEDIUM, Difficulty.HARD)));
        }
        List<PickedProblem> picked = problems.pick(interview.getCandidateName(), interview.getCompany().getName(),
                requests, requestedProblems);
        CodeLanguage language = codingLanguage(interview);
        Interviewer opener = slots.getFirst().askedBy();
        String greeting = CodingScript.greeting(interview.getCandidateName(), opener, interview.getInterviewers(),
                interview.getMode());
        if (introduction)
        {
            interview.plan(opener, "Introduction",
                    greeting + " " + CodingScript.introduction(ThreadLocalRandom.current()), false, null);
        }
        Interviewer previous = introduction ? opener : null;
        for (int i = 0; i < codingSlots.size(); i++)
        {
            PlanSlot slot = codingSlots.get(i);
            PickedProblem p = picked.get(i);
            boolean newSpeaker = previous != null && !previous.getId().equals(slot.askedBy().getId());
            String text = CodingScript.lead(i, introduction, newSpeaker, greeting) + p.definition().spokenPrompt().strip();
            String topic = slot.topic() != null ? slot.topic()
                    : p.mainConcept() != null ? p.mainConcept().label() : RoundPlanner.blankToNull(p.definition().topic());
            interview.plan(slot.askedBy(), topic, text, false, language).attachProblem(p.definition())
                    .linkCatalog(p.problemId());
            previous = slot.askedBy();
        }
    }

    /**
     * The language a coding round starts in: the one the role or job description names (Java or Python, when only
     * one is named), else the one the candidate last coded a catalog problem in, else Java. The candidate can
     * switch in the editor.
     */
    private CodeLanguage codingLanguage(Interview interview)
    {
        String text = ((interview.getTargetRole() == null ? "" : interview.getTargetRole()) + " "
                + (interview.getJobDescription() == null ? "" : interview.getJobDescription())).toLowerCase(Locale.ROOT);
        boolean python = text.contains("python");
        boolean java = JAVA_WORD.matcher(text).find();
        if (python != java)
        {
            return python ? CodeLanguage.PYTHON : CodeLanguage.JAVA;
        }
        return problems.lastLanguage(interview.getCandidateName())
                .filter(l -> l == CodeLanguage.JAVA || l == CodeLanguage.PYTHON).orElse(CodeLanguage.JAVA);
    }
}
