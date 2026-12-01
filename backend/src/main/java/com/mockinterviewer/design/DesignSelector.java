package com.mockinterviewer.design;

import com.mockinterviewer.problem.AttemptStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Picks a round's design problems from the catalog, in code. A problem is excluded when the candidate did it well
 * ({@link DesignAttempt#doneWell}) within {@link #REPEAT_WINDOW}, or was asked it at all (reached it) within
 * {@link #COOLDOWN}. Per slot the first level with a candidate wins: 0 a problem on the slot's focus topic (any
 * problem when the slot has none), not excluded; 1 any topic, not excluded; 2 excluded allowed, least recently
 * attempted first. A problem is never used twice in one round unless the catalog runs out. Within a level:
 * company-tagged first, then never attempted, then lowest best score, then random.
 */
final class DesignSelector
{

    public static final Duration REPEAT_WINDOW = Duration.ofDays(90);
    public static final Duration COOLDOWN = Duration.ofDays(7);

    private final List<DesignProblem> catalog;
    private final Map<String, History> history;
    private final Set<String> companyTags;
    private final Random random;
    private final Instant now;

    /** What the candidate did with one problem before. */
    record History(Instant lastReached, Instant lastDoneWell, Integer bestScore)
    {
    }

    record Pick(DesignProblem problem, int level)
    {
    }

    DesignSelector(List<DesignProblem> catalog, Map<String, History> history, Set<String> companyTags, Random random,
            Instant now)
    {
        this.catalog = catalog;
        this.history = history;
        this.companyTags = companyTags;
        this.random = random;
        this.now = now;
    }

    /** One history entry per problem slug, from the candidate's attempts (any order). */
    static Map<String, History> history(List<DesignAttempt> attempts)
    {
        Map<String, History> result = new HashMap<>();
        for (DesignAttempt a : attempts)
        {
            History h = result.getOrDefault(a.getSlug(), new History(null, null, null));
            Instant reached = a.getStatus() == AttemptStatus.NOT_REACHED ? h.lastReached()
                    : later(h.lastReached(), a.getAttemptedAt());
            Instant well = a.doneWell() ? later(h.lastDoneWell(), a.getAttemptedAt()) : h.lastDoneWell();
            Integer best = h.bestScore();
            if (a.getScore() != null)
            {
                best = best == null ? a.getScore() : Integer.valueOf(Math.max(best, a.getScore()));
            }
            result.put(a.getSlug(), new History(reached, well, best));
        }
        return result;
    }

    /** One problem per slot; {@code slotTopics} holds each slot's focus topic, or null. */
    List<Pick> pick(List<String> slotTopics)
    {
        return pick(slotTopics, List.of());
    }

    /**
     * As above, with problems asked for by name: they fill the first slots, in order, whatever the history says
     * (the candidate chose them); the remaining slots are picked as usual, never repeating them.
     */
    List<Pick> pick(List<String> slotTopics, List<DesignProblem> required)
    {
        List<Pick> picks = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int i = 0; i < slotTopics.size(); i++)
        {
            if (i < required.size())
            {
                used.add(required.get(i).slug());
                picks.add(new Pick(required.get(i), -1));
                continue;
            }
            String topic = slotTopics.get(i);
            Pick pick = pickOne(topic, used);
            if (pick == null)
            {
                break;
            }
            used.add(pick.problem().slug());
            picks.add(pick);
        }
        return picks;
    }

    private Pick pickOne(String topic, Set<String> used)
    {
        for (int level = 0; level <= 2; level++)
        {
            List<DesignProblem> candidates = new ArrayList<>();
            for (DesignProblem p : catalog)
            {
                if (!used.contains(p.slug()) && fits(p, topic, level))
                {
                    candidates.add(p);
                }
            }
            if (!candidates.isEmpty())
            {
                return new Pick(best(candidates, level), level);
            }
        }
        // More slots than problems: reuse rather than fail.
        return catalog.isEmpty() ? null : new Pick(best(new ArrayList<>(catalog), 2), 3);
    }

    private boolean fits(DesignProblem p, String topic, int level)
    {
        return switch (level)
        {
            case 0 -> !excluded(p) && (topic == null || p.topics().contains(topic));
            case 1 -> !excluded(p);
            default -> true;
        };
    }

    boolean excluded(DesignProblem p)
    {
        History h = history.get(p.slug());
        if (h == null)
        {
            return false;
        }
        return within(h.lastDoneWell(), REPEAT_WINDOW) || within(h.lastReached(), COOLDOWN);
    }

    private DesignProblem best(List<DesignProblem> candidates, int level)
    {
        Collections.shuffle(candidates, random);
        Comparator<DesignProblem> order = Comparator.comparing((DesignProblem p) -> !tagged(p))
                .thenComparing(p -> history.containsKey(p.slug()));
        if (level >= 2)
        {
            // Excluded ones allowed: the one seen longest ago first.
            order = order.thenComparing(p -> lastSeen(p), Comparator.nullsFirst(Comparator.naturalOrder()));
        }
        order = order.thenComparing(p -> bestScore(p), Comparator.nullsFirst(Comparator.naturalOrder()));
        candidates.sort(order);
        return candidates.getFirst();
    }

    private boolean tagged(DesignProblem p)
    {
        return p.companies().stream().anyMatch(companyTags::contains);
    }

    private Instant lastSeen(DesignProblem p)
    {
        History h = history.get(p.slug());
        return h == null ? null : h.lastReached();
    }

    private Integer bestScore(DesignProblem p)
    {
        History h = history.get(p.slug());
        return h == null ? null : h.bestScore();
    }

    private boolean within(Instant at, Duration window)
    {
        return at != null && at.isAfter(now.minus(window));
    }

    private static Instant later(Instant a, Instant b)
    {
        return a == null || b.isAfter(a) ? b : a;
    }
}
