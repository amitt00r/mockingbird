package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodeEditor;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.ai.InterviewAi.PlanSlot;
import com.mockinterviewer.topic.TopicCatalog;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link RoundType#STANDARD}: one planning call writes every question, introduction included. */
@Component
@RequiredArgsConstructor
class StandardRoundPlanner implements RoundPlanner
{

    private final InterviewAi ai;

    @Override
    public void plan(Interview interview, List<PlanSlot> slots, boolean introduction, List<String> requestedProblems)
    {
        List<PlannedQuestion> planned = ai.planInterview(interview, slots);
        for (int i = 0; i < slots.size(); i++)
        {
            PlanSlot slot = slots.get(i);
            boolean introSlot = introduction && i == 0;
            PlannedQuestion q = planned.get(i);
            // With focus topics the label is the topic itself, so per-topic results add up.
            String topic = introSlot ? "Introduction"
                    : slot.topic() != null ? slot.topic() : RoundPlanner.blankToNull(q.topic());
            // The whiteboard wins if both are asked for; the introduction asks for neither.
            boolean board = !introSlot && q.whiteboard();
            CodeLanguage code = introSlot || board ? null : CodeEditor.language(q.code());
            interview.plan(slot.askedBy(), topic, q.question().strip(), board, code)
                    .categorize(introSlot ? List.of() : TopicCatalog.categories(q.categories(), slot.topic()));
        }
    }
}
