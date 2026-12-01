package com.mockinterviewer.design;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Finds a catalog design problem by name, so a round can be asked for a specific one ("URL shortener", "design
 * WhatsApp"). A problem's names are its title, its slug and its aliases, compared in lower case with punctuation
 * dropped; a name matches exactly, with "design a" and suchlike dropped, or close enough to forgive a typo
 * ("url shorter").
 */
final class DesignMatcher
{

    /** How alike two names must be (1 - edit distance / longer length) to count as a typo of each other. */
    public static final double SIMILAR = 0.8;
    public static final Set<String> FILLER = Set.of("design", "a", "an", "the", "system", "service", "like", "for",
            "of", "clone", "build", "me", "to", "please", "interview", "on", "about", "problem");

    private final List<DesignProblem> catalog;

    DesignMatcher(List<DesignProblem> catalog)
    {
        this.catalog = catalog;
    }

    /** The problem a name asks for, if one matches (the closest when several are close). */
    Optional<DesignProblem> resolve(String name)
    {
        String key = core(normalise(name));
        if (key.isEmpty())
        {
            return Optional.empty();
        }
        DesignProblem best = null;
        double bestScore = 0;
        for (DesignProblem p : catalog)
        {
            for (String n : names(p))
            {
                String candidate = core(n);
                double score = candidate.equals(key) ? 1.0 : similarity(candidate, key);
                if (score > bestScore)
                {
                    best = p;
                    bestScore = score;
                }
            }
        }
        return bestScore >= SIMILAR ? Optional.of(best) : Optional.empty();
    }

    /** Up to {@code limit} titles closest to a name that matched none, for an error message. */
    List<String> suggestions(String name, int limit)
    {
        String key = core(normalise(name));
        return catalog.stream()
                .sorted(Comparator.comparingDouble((DesignProblem p) -> -names(p).stream()
                        .mapToDouble(n -> Math.max(similarity(core(n), key), sharedWords(core(n), key))).max()
                        .orElse(0)))
                .limit(limit).map(DesignProblem::title).toList();
    }

    private static List<String> names(DesignProblem p)
    {
        List<String> names = new ArrayList<>();
        names.add(normalise(p.title()));
        names.add(normalise(p.slug()));
        p.aliases().forEach(a -> names.add(normalise(a)));
        return names;
    }

    /** Lower case letters and digits, single spaces ("Booking.com" is "booking com"). */
    static String normalise(String s)
    {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    /** The name without filler words ("design a url shortener service" is "url shortener"). */
    private static String core(String name)
    {
        List<String> kept = Arrays.stream(name.split(" ")).filter(w -> !w.isEmpty() && !FILLER.contains(w)).toList();
        return kept.isEmpty() ? name : String.join(" ", kept);
    }

    static double similarity(String a, String b)
    {
        int longer = Math.max(a.length(), b.length());
        return longer == 0 ? 1.0 : 1.0 - (double) distance(a, b) / longer;
    }

    private static double sharedWords(String a, String b)
    {
        Set<String> wa = new java.util.HashSet<>(Arrays.asList(a.split(" ")));
        long shared = Arrays.stream(b.split(" ")).distinct().filter(wa::contains).count();
        return shared == 0 ? 0 : 0.5 + 0.1 * shared;
    }

    private static int distance(String a, String b)
    {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++)
        {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++)
        {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++)
            {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
