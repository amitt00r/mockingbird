package com.mockinterviewer.ai;

/**
 * Tokens one request (or, summed, a session) used. {@code inputTokens} is uncached input only; cached input is
 * {@code cacheReadTokens} (served from the prompt cache) or {@code cacheWriteTokens} (written to it), so the three add
 * up to everything sent. Providers that don't report a figure give 0.
 */
public record TokenUsage(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens)
{

    public static final TokenUsage NONE = new TokenUsage(0, 0, 0, 0);

    public TokenUsage plus(TokenUsage other)
    {
        return new TokenUsage(inputTokens + other.inputTokens, outputTokens + other.outputTokens,
                cacheReadTokens + other.cacheReadTokens, cacheWriteTokens + other.cacheWriteTokens);
    }

    /** Everything sent, cached or not. */
    public long promptTokens()
    {
        return inputTokens + cacheReadTokens + cacheWriteTokens;
    }

    /** Everything sent and received. */
    public long totalTokens()
    {
        return promptTokens() + outputTokens;
    }

    /** "1200 in + 30000 cached + 0 cache write / 450 out", for logs. */
    @Override
    public String toString()
    {
        return inputTokens + " in + " + cacheReadTokens + " cached + " + cacheWriteTokens + " cache write / "
                + outputTokens + " out";
    }
}
