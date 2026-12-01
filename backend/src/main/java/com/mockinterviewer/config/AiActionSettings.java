package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.ModelTier;
import com.mockinterviewer.ai.ReasoningDepth;
import java.util.EnumMap;
import java.util.Map;

/**
 * How each {@link AiAction} is run: its reasoning depth and model tier, from {@code app.ai.actions.<action>} where
 * set, else the action's defaults. Lets an action move to the other model or depth without a code change, e.g.
 *
 * <pre>
 * app.ai.actions:
 *   evaluate-answer:
 *     model-tier: efficiency      # main | efficiency
 *     reasoning-depth: thorough   # quick | thorough
 * </pre>
 *
 * @param overrides the actions configured in {@code app.ai.actions}; null or empty means every action keeps its
 *                  defaults
 */
public record AiActionSettings(Map<AiAction, ActionOverride> overrides) {

    /** One action's overrides; either may be null (keep the action's default). */
    public record ActionOverride(ModelTier modelTier, ReasoningDepth reasoningDepth) {
    }

    public AiActionSettings {
        overrides = overrides == null || overrides.isEmpty() ? Map.of() : new EnumMap<>(overrides);
    }

    public ModelTier modelTier(AiAction action) {
        ActionOverride o = overrides.get(action);
        return o != null && o.modelTier() != null ? o.modelTier() : action.getDefaultModelTier();
    }

    public ReasoningDepth reasoningDepth(AiAction action) {
        ActionOverride o = overrides.get(action);
        return o != null && o.reasoningDepth() != null ? o.reasoningDepth() : action.getDefaultReasoningDepth();
    }

    /** "EVALUATE_ANSWER main/quick, ..." for the startup log. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (AiAction action : AiAction.values()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(action).append(' ').append(modelTier(action).name().toLowerCase()).append('/')
                    .append(reasoningDepth(action).name().toLowerCase());
        }
        return sb.toString();
    }
}
