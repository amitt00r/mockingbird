package com.mockinterviewer.config;

import com.mockinterviewer.ai.AiCall;
import com.mockinterviewer.ai.ModelTier;
import com.mockinterviewer.ai.ReasoningDepth;
import java.util.EnumMap;
import java.util.Map;

/**
 * How each {@link AiCall} is run: its reasoning depth and model tier, from {@code app.ai.calls.<call>} where set,
 * else the call's defaults. Lets a call move to the other model or depth without a code change, e.g.
 *
 * <pre>
 * app.ai.calls:
 *   evaluate-answer:
 *     model-tier: efficiency      # main | efficiency
 *     reasoning-depth: thorough   # quick | thorough
 * </pre>
 */
public final class AiCallSettings {

    /** One call's overrides; either may be null (keep the call's default). */
    public record CallOverride(ModelTier modelTier, ReasoningDepth reasoningDepth) {
    }

    private final Map<AiCall, CallOverride> overrides;

    public AiCallSettings(Map<AiCall, CallOverride> overrides) {
        this.overrides = overrides == null || overrides.isEmpty() ? Map.of() : new EnumMap<>(overrides);
    }

    public ModelTier modelTier(AiCall call) {
        CallOverride o = overrides.get(call);
        return o != null && o.modelTier() != null ? o.modelTier() : call.defaultModelTier();
    }

    public ReasoningDepth reasoningDepth(AiCall call) {
        CallOverride o = overrides.get(call);
        return o != null && o.reasoningDepth() != null ? o.reasoningDepth() : call.defaultReasoningDepth();
    }

    /** "EVALUATE_ANSWER main/quick, ..." for the startup log. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (AiCall call : AiCall.values()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(call).append(' ').append(modelTier(call).name().toLowerCase()).append('/')
                    .append(reasoningDepth(call).name().toLowerCase());
        }
        return sb.toString();
    }
}
