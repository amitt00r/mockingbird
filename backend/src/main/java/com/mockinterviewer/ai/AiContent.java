package com.mockinterviewer.ai;

/** One part of a structured request's user message, in order. */
public sealed interface AiContent
{

    /**
     * Plain text. {@code cacheBreakpoint} marks the end of a prefix later requests repeat (providers with explicit
     * prompt caching cache everything up to here, for an hour; others cache prefixes automatically and ignore it). At
     * most three per request: providers may add one of their own.
     */
    record Text(String text, boolean cacheBreakpoint) implements AiContent
    {
        public Text(String text)
        {
            this(text, false);
        }
    }

    /** A document: a PDF ({@code pdf}) or UTF-8 text. */
    record Document(String title, byte[] data, boolean pdf) implements AiContent
    {
    }

    /** A PNG image. */
    record Image(byte[] png) implements AiContent
    {
    }
}
