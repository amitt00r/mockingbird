package com.mockinterviewer.ai;

/**
 * Told about every AI response the moment it arrives, before its output is checked, so tokens spent on a refused,
 * cut-off or unusable reply are counted too. Providers call it; {@code billing.BillingService} records it.
 */
@FunctionalInterface
public interface AiUsageListener
{

    AiUsageListener NONE = (action, provider, model, usage) ->
    {
    };

    /**
     * @param provider the vendor's display name, e.g. "Claude"
     * @param model the model the request ran on
     */
    void used(AiAction action, String provider, String model, TokenUsage usage);
}
