package com.mockinterviewer.interview;

import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.interviewer.Interviewer;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * {@link RoundType#SYSTEM_DESIGN}: a system design round's plan, without an AI call. The problems are picked from
 * the design catalog in code ({@link DesignService#pick}: none the candidate did well in the last 3 months or saw in
 * the last week, on the slot's focus topic when there is one), except problems asked for by name, which come first; what the interviewers say around them comes from
 * {@link DesignScript}. Each question carries its problem and brief and is drawn on the whiteboard.
 */
@Component
class DesignRoundPlanner implements RoundPlanner {

    private final DesignService designs;

    DesignRoundPlanner(DesignService designs) {
        this.designs = designs;
    }

    @Override
    public void plan(Interview interview, List<PlanSlot> slots, boolean introduction, List<String> requestedProblems) {
        int intro = introduction ? 1 : 0;
        List<PlanSlot> designSlots = slots.subList(intro, slots.size());
        List<DesignProblem> picked = designs.pick(interview.getCandidateName(), interview.getCompany().getName(),
                designSlots.stream().map(PlanSlot::topic).toList(), requestedProblems);
        Interviewer opener = slots.getFirst().askedBy();
        String greeting = CodingScript.greeting(interview.getCandidateName(), opener, interview.getInterviewers(),
                interview.getMode());
        if (introduction) {
            interview.plan(opener, "Introduction",
                    greeting + " " + DesignScript.introduction(ThreadLocalRandom.current()), false, null);
        }
        Interviewer previous = introduction ? opener : null;
        for (int i = 0; i < designSlots.size(); i++) {
            PlanSlot slot = designSlots.get(i);
            DesignProblem problem = picked.get(i);
            boolean newSpeaker = previous != null && !previous.getId().equals(slot.askedBy().getId());
            String text = DesignScript.lead(i, introduction, newSpeaker, greeting) + problem.prompt().strip();
            String topic = slot.topic() != null ? slot.topic() : "High-Level System Design";
            // Scoping comes first, so the board opens when the design starts, not with the question.
            interview.plan(slot.askedBy(), topic, text, false, null).attachDesign(problem);
            previous = slot.askedBy();
        }
    }
}
