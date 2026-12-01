package com.mockinterviewer.interview;

import java.util.List;

/** Small helpers shared by the interview services. */
final class Values
{

    private Values()
    {
    }

    /** "1m 05s" style, or "unknown time" when the browser didn't send a timing. */
    static String seconds(Number value)
    {
        if (value == null)
        {
            return "unknown time";
        }
        long s = value.longValue();
        return s >= 60 ? String.format("%dm %02ds", s / 60, s % 60) : s + "s";
    }

    static int clamp(int v, int min, int max)
    {
        return Math.max(min, Math.min(max, v));
    }

    static String blankToNull(String s)
    {
        return s == null || s.isBlank() ? null : s.strip();
    }

    static <T> List<T> nullToEmpty(List<T> list)
    {
        return list == null ? List.of() : list;
    }
}
