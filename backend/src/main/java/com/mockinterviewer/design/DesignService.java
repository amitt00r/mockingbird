package com.mockinterviewer.design;

import com.mockinterviewer.problem.AttemptStatus;
import com.mockinterviewer.problem.ProblemService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** System design problems: picking them for a round, and the attempts that keep them from repeating. */
@Service
@Transactional
@RequiredArgsConstructor
@Slf4j
public class DesignService
{

    /** Focus topics worth suggesting for a design round: those at least this many catalog problems cover. */
    public static final int MIN_PROBLEMS_PER_TOPIC = 3;

    /** The topic every design problem has. */
    public static final String EVERY_PROBLEM_TOPIC = "High-Level System Design";

    private final DesignCatalog catalog;
    private final DesignAttemptRepository attempts;

    /** The catalog's problems in file order, for the start form's and the assistant's problem lists. */
    @Transactional(readOnly = true)
    public List<DesignProblem> catalog()
    {
        return catalog.all();
    }

    /**
     * Focus topics that make sense for a design round: the ones at least {@link #MIN_PROBLEMS_PER_TOPIC} problems
     * exercise, most common first, without High-Level System Design (every problem is about that).
     */
    public List<String> suggestedTopics()
    {
        Map<String, Integer> count = new HashMap<>();
        catalog.all().forEach(p -> p.topics().forEach(t -> count.merge(t, 1, Integer::sum)));
        return count.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_PROBLEMS_PER_TOPIC && !e.getKey().equals(EVERY_PROBLEM_TOPIC))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey).toList();
    }

    /** Problems asked for by name: those found, in order (each once), and the names that matched none. */
    public record Resolution(List<DesignProblem> found, List<Unknown> unknown)
    {
    }

    /** A name that matched no problem, with the closest titles to suggest instead. */
    public record Unknown(String name, List<String> suggestions)
    {
    }

    /** Looks up problems asked for by name (title, alias or close to one: "url shorter" finds URL Shortener). */
    public Resolution resolve(List<String> names)
    {
        DesignMatcher matcher = new DesignMatcher(catalog.all());
        List<DesignProblem> found = new ArrayList<>();
        List<Unknown> unknown = new ArrayList<>();
        for (String name : names == null ? List.<String>of() : names)
        {
            if (name == null || name.isBlank())
            {
                continue;
            }
            matcher.resolve(name).ifPresentOrElse(p ->
            {
                if (!found.contains(p))
                {
                    found.add(p);
                }
            }, () -> unknown.add(new Unknown(name.strip(), matcher.suggestions(name, 3))));
        }
        return new Resolution(found, unknown);
    }

    /** One problem per slot ({@code slotTopics}: each slot's focus topic or null); see {@link DesignSelector}. */
    @Transactional(readOnly = true)
    public List<DesignProblem> pick(Long candidateId, String companyName, List<String> slotTopics)
    {
        return pick(candidateId, companyName, slotTopics, List.of());
    }

    /** As above; {@code requiredSlugs} (asked for by name) fill the first slots, in order. */
    @Transactional(readOnly = true)
    public List<DesignProblem> pick(Long candidateId, String companyName, List<String> slotTopics,
            List<String> requiredSlugs)
    {
        return pick(candidateId, companyName, slotTopics, requiredSlugs, ThreadLocalRandom.current());
    }

    List<DesignProblem> pick(Long candidateId, String companyName, List<String> slotTopics,
            List<String> requiredSlugs, Random random)
    {
        List<DesignProblem> required = requiredSlugs.stream().map(catalog::find)
                .flatMap(Optional::stream).toList();
        List<DesignProblem> all = catalog.all();
        Set<String> known = new HashSet<>();
        all.forEach(p -> known.addAll(p.companies()));
        Set<String> tags = ProblemService.matchCompanyTags(companyName, known);
        List<DesignSelector.Pick> picks = new DesignSelector(all,
                DesignSelector.history(attempts.findByCandidateIdOrderByAttemptedAtDesc(candidateId)),
                tags, random, Instant.now()).pick(slotTopics, required);
        if (picks.size() < slotTopics.size())
        {
            throw new IllegalStateException("The system design catalog is empty.");
        }
        log.info("Picked designs for candidate {} at {} (tags {}): {}", candidateId, companyName, tags, picks.stream()
                .map(p -> p.problem().slug() + (p.level() < 0 ? " (asked for)" : p.level() > 0 ? " (level " + p.level() + ")" : ""))
                .toList());
        return picks.stream().map(DesignSelector.Pick::problem).toList();
    }

    /** How the candidate did on one design problem in an ended interview. */
    public record AttemptRecord(String slug, Long candidateId, AttemptStatus status, Integer score)
    {
    }

    /** Stores an ended interview's attempts, once per interview. */
    public void recordAttempts(Long interviewId, Instant at, List<AttemptRecord> records)
    {
        if (records.isEmpty() || attempts.existsByInterviewId(interviewId))
        {
            return;
        }
        for (AttemptRecord r : records)
        {
            attempts.save(new DesignAttempt(r.slug(), interviewId, r.candidateId(),
                    r.status(), r.score(), at));
        }
    }

    public void deleteAttempts(Collection<Long> interviewIds)
    {
        if (!interviewIds.isEmpty())
        {
            attempts.deleteByInterviewIds(interviewIds);
        }
    }

    /** Each problem's most recent attempt the candidate reached (answered or skipped), by slug; empty without one. */
    @Transactional(readOnly = true)
    public Map<String, DesignAttempt> lastAttempts(Long candidateId)
    {
        Map<String, DesignAttempt> last = new HashMap<>();
        if (candidateId == null)
        {
            return last;
        }
        for (DesignAttempt a : attempts.findByCandidateIdOrderByAttemptedAtDesc(candidateId))
        {
            if (a.getStatus() != AttemptStatus.NOT_REACHED)
            {
                last.putIfAbsent(a.getSlug(), a);
            }
        }
        return last;
    }

    /** The slugs of the problems the candidate has done well ({@link DesignAttempt#doneWell}) at least once. */
    @Transactional(readOnly = true)
    public Set<String> solvedSlugs(Long candidateId)
    {
        Set<String> solved = new HashSet<>();
        if (candidateId != null)
        {
            attempts.findByCandidateIdOrderByAttemptedAtDesc(candidateId).stream().filter(DesignAttempt::doneWell)
                    .forEach(a -> solved.add(a.getSlug()));
        }
        return solved;
    }

    /** The candidate's attempts, newest first (tests). */
    @Transactional(readOnly = true)
    public List<DesignAttempt> attemptsOf(Long candidateId)
    {
        return attempts.findByCandidateIdOrderByAttemptedAtDesc(candidateId);
    }

    /** Links attempts recorded before candidates existed to the candidate of these interviews. */
    public void assignCandidate(Long candidateId, Collection<Long> interviewIds)
    {
        if (!interviewIds.isEmpty())
        {
            attempts.assignCandidate(candidateId, interviewIds);
        }
    }
}
