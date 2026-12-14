package com.mockinterviewer.speech;

/**
 * Whether a speech service can be used now.
 *
 * @param enabled false when it isn't set up or can't be reached; the UI then works without it
 * @param reason  why it can't be used, for display; null when it can
 */
public record Availability(boolean enabled, String reason)
{

    public static final Availability READY = new Availability(true, null);

    public static Availability off(String reason)
    {
        return new Availability(false, reason);
    }
}
