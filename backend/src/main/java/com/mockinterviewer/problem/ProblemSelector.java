package com.mockinterviewer.problem;

import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Picks a coding round's problems from the catalog, in code: no AI involved. Pure (no database), so it is tested
 * directly.
 *
 * <p>For each slot, in order, the first of these levels with any candidate wins, so a pick never comes up empty:
 * <ol start="0">
 * <li>the slot's concepts and difficulty, a main concept no earlier slot used, and not excluded: excluded means
 * solved well ({@link ProblemAttempt#solvedWell}) within {@link #REPEAT_WINDOW}, or asked at all (answered or
 * skipped, not merely planned) within {@link #COOLDOWN};</li>
 * <li>any difficulty;</li>
 * <li>main concepts may repeat;</li>
 * <li>excluded problems allowed, the least recently attempted first (never-solved before solved);</li>
 * <li>any concept.</li>
 * </ol>
 * Within a level: problems tagged for the interview's company first, then never attempted, then the lowest best
 * score, then at random.
 */
final class ProblemSelector
{

    public static final Period REPEAT_WINDOW = Period.ofMonths(3);
    public static final Duration COOLDOWN = Duration.ofDays(7);
    public static final History NONE = new History(null, false, false, null);

    private final List<Problem> catalog;
    private final Map<Long, History> history;
    private final Set<String> companyTags;
    private final Random random;

    /** What one slot asks for; empty concepts mean any. */
    record Slot(Set<Concept> concepts, Set<Difficulty> difficulties)
    {
    }

    /** One candidate's record with one problem. */
    record History(Instant lastAttempt, boolean excluded, boolean solvedWellRecently, Integer bestScore)
    {
    }

    /** A chosen problem and the level (0-4) it was found at, for the log. */
    record Pick(Problem problem, int level)
    {
    }

    ProblemSelector(List<Problem> catalog, Map<Long, History> history, Set<String> companyTags, Random random)
    {
        this.catalog = catalog;
        this.history = history;
        this.companyTags = companyTags;
        this.random = random;
    }

    /** Each problem's history from one candidate's attempts. */
    static Map<Long, History> history(List<ProblemAttempt> attempts, Instant now)
    {
        Instant repeatSince = now.atZone(ZoneOffset.UTC).minus(REPEAT_WINDOW).toInstant();
        Instant cooldownSince = now.minus(COOLDOWN);
        Map<Long, List<ProblemAttempt>> byProblem = new HashMap<>();
        // A problem the interview ended before reaching was never seen: it neither cools down nor counts as solved.
        attempts.stream().filter(a -> a.getStatus() != AttemptStatus.NOT_REACHED)
                .forEach(a -> byProblem.computeIfAbsent(a.getProblem().getId(), k -> new ArrayList<>()).add(a));
        Map<Long, History> result = new HashMap<>();
        byProblem.forEach((id, list) ->
        {
            Instant last = list.stream().map(ProblemAttempt::getAttemptedAt).max(Comparator.naturalOrder()).orElseThrow();
            boolean solved = list.stream().anyMatch(a -> a.solvedWell() && !a.getAttemptedAt().isBefore(repeatSince));
            Integer best = list.stream().map(ProblemAttempt::getScore).filter(s -> s != null)
                    .max(Comparator.naturalOrder()).orElse(null);
            result.put(id, new History(last, solved || !last.isBefore(cooldownSince), solved, best));
        });
        return result;
    }

    List<Pick> pick(List<Slot> slots)
    {
        List<Pick> picks = new ArrayList<>();
        Set<Long> chosen = new HashSet<>();
        Set<Concept> usedConcepts = EnumSet.noneOf(Concept.class);
        for (Slot slot : slots)
        {
            Pick pick = pickOne(slot, chosen, usedConcepts);
            if (pick == null)
            {
                break;
            }
            picks.add(pick);
            chosen.add(pick.problem().getId());
            if (pick.problem().getMainConcept() != null)
            {
                usedConcepts.add(pick.problem().getMainConcept());
            }
        }
        return picks;
    }

    private Pick pickOne(Slot slot, Set<Long> chosen, Set<Concept> usedConcepts)
    {
        for (int level = 0; level <= 4; level++)
        {
            int l = level;
            List<Problem> candidates = new ArrayList<>(catalog.stream()
                    .filter(p -> !chosen.contains(p.getId()))
                    .filter(p -> l >= 4 || slot.concepts().isEmpty()
                            || p.getConcepts().stream().anyMatch(slot.concepts()::contains))
                    .filter(p -> l >= 1 || slot.difficulties().isEmpty() || slot.difficulties().contains(p.getDifficulty()))
                    .filter(p -> l >= 2 || p.getMainConcept() == null || !usedConcepts.contains(p.getMainConcept()))
                    .filter(p -> l >= 3 || !historyOf(p).excluded())
                    .toList());
            if (candidates.isEmpty())
            {
                continue;
            }
            Collections.shuffle(candidates, random);
            Comparator<Problem> order = Comparator.comparing((Problem p) -> !tagged(p))
                    .thenComparing(p -> historyOf(p).lastAttempt() != null)
                    .thenComparing(p -> historyOf(p).bestScore() == null ? -1 : historyOf(p).bestScore());
            if (l >= 3)
            {
                order = Comparator.comparing((Problem p) -> historyOf(p).solvedWellRecently())
                        .thenComparing(p -> historyOf(p).lastAttempt(), Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(order);
            }
            candidates.sort(order);
            return new Pick(candidates.getFirst(), l);
        }
        return null;
    }

    private History historyOf(Problem p)
    {
        return history.getOrDefault(p.getId(), NONE);
    }

    private boolean tagged(Problem p)
    {
        return p.getCompanies().stream().anyMatch(companyTags::contains);
    }
}
