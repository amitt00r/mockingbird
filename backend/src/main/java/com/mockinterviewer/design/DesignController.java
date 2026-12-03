package com.mockinterviewer.design;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The system design catalog for the start form's catalog browser. */
@RestController
@RequestMapping("/api/design-problems")
@RequiredArgsConstructor
public class DesignController
{

    private final DesignService designs;

    /**
     * A catalog problem without its interviewer brief: what a candidate may see before choosing it ({@code prompt}
     * is how the interviewer poses it).
     * {@code lastAttempt} is the given candidate's most recent go at it (null when none, or no candidate given);
     * {@code solved}: any of their attempts was done well (scored 6/10 or more).
     */
    public record DesignProblemSummary(String slug, String title, String description, String prompt, List<String> aliases,
            List<String> topics, List<String> companies, LastAttempt lastAttempt, boolean solved)
    {
    }

    /** When the candidate last reached a problem, and how it went (score null when not scored). */
    public record LastAttempt(Instant at, String status, Integer score)
    {
    }

    @GetMapping
    public List<DesignProblemSummary> list(@RequestParam(required = false) Long candidateId)
    {
        Map<String, DesignAttempt> last = designs.lastAttempts(candidateId);
        Set<String> solved = designs.solvedSlugs(candidateId);
        return designs.catalog().stream().map(p ->
        {
            DesignAttempt a = last.get(p.slug());
            return new DesignProblemSummary(p.slug(), p.title(), p.description(), p.prompt(), p.aliases(),
                    p.topics().stream().filter(t -> !t.equals(DesignService.EVERY_PROBLEM_TOPIC)).toList(),
                    p.companies(), a == null ? null : new LastAttempt(a.getAttemptedAt(), a.getStatus().name(),
                            a.getScore()), solved.contains(p.slug()));
        }).toList();
    }
}
