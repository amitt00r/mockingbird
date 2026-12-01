package com.mockinterviewer.ai;

import static com.mockinterviewer.ai.PromptTemplates.model;

import com.mockinterviewer.interview.DesignPhase;
import com.mockinterviewer.interview.RoundType;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * The parts of the interview prompts that depend on the round type, from {@code prompts/rounds/<type>/}
 * ({@code SYSTEM_DESIGN} → {@code system-design}): one file per part, a missing file meaning an empty part. Only
 * {@code unit} is required, so a new {@link RoundType} fails at startup until it has a folder. A part may be a
 * template ({@code .mustache}), rendered with the design phases.
 *
 * @param formatLabel   appended to "Format: one-on-one interview", e.g. ", coding round (...)"; empty for none
 * @param unit          what a main question is called in prompts ("coding problem")
 * @param followUps     how follow-ups go, after the count in the format line; empty states the follow-up limit
 * @param guidance      how the interviewers run this kind of round, in the interview setup
 * @param followUpRules added to the turn task's FOLLOW_UP option
 * @param turnRules     added to the turn task after the actions
 * @param moveOn        added to the turn task while a follow-up is still allowed: when a question is done
 * @param finalGuidance added to the final evaluation task
 */
record RoundPrompts(String formatLabel, String unit, String followUps, String guidance, String followUpRules,
        String turnRules, String moveOn, String finalGuidance)
{

    private static final Map<RoundType, RoundPrompts> BY_TYPE = new EnumMap<>(RoundType.class);

    static
    {
        for (RoundType type : RoundType.values())
        {
            BY_TYPE.put(type, load(type));
        }
    }

    static RoundPrompts of(RoundType type)
    {
        return BY_TYPE.get(type);
    }

    private static RoundPrompts load(RoundType type)
    {
        String folder = "rounds/" + type.name().toLowerCase().replace('_', '-') + "/";
        return new RoundPrompts(part(folder + "format-label"), PromptTemplates.text(folder + "unit"),
                part(folder + "follow-ups"), part(folder + "guidance"), part(folder + "follow-up-rules"),
                part(folder + "turn-rules"), part(folder + "move-on"), part(folder + "final-guidance"));
    }

    private static String part(String name)
    {
        if (PromptTemplates.hasTemplate(name))
        {
            return PromptTemplates.render(name, model("phases", Arrays.stream(DesignPhase.values())
                    .map(p -> model("number", p.ordinal() + 1, "label", p.label(), "budgetMinutes", p.budgetMinutes(),
                            "goal", p.goal(), "interviewer", p.interviewer()))
                    .toList())).replaceAll("\n+$", "");
        }
        return PromptTemplates.optionalText(name).orElse("");
    }
}
