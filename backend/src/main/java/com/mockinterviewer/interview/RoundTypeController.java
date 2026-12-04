package com.mockinterviewer.interview;

import com.mockinterviewer.config.AiProperties;
import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.problem.Concept;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The round types and their formats, so the start form offers whatever types exist without mirroring them. */
@RestController
@RequestMapping("/api/round-types")
@RequiredArgsConstructor
public class RoundTypeController
{

    private final AiProperties props;
    private final DesignService designs;

    /**
     * One round type as the start form needs it. {@code defaultQuestions} is resolved (the configured count for
     * types without their own); {@code minutesPerQuestion} is the time one main question is given;
     * {@code openEndedFollowUps} means the AI decides how many follow-ups a question gets;
     * {@code planning} CATALOG means the candidate may choose the problems from a catalog (and the round's
     * description doesn't shape them); {@code topics}, when not empty, are the only focus topics worth suggesting (those the type's catalog covers);
     * {@code phases} are the steps each main question goes through (system design), empty otherwise.
     */
    public record RoundTypeResponse(RoundType type, String label, String summary, String unit, String units,
            int minQuestions, int maxQuestions, int defaultQuestions, int minutesPerQuestion, boolean openEndedFollowUps,
            RoundType.Planning planning,
            List<String> topicCategories, List<String> topics, List<PhaseInfo> phases)
    {
    }

    /** A step each main question of the round goes through, with its share of the time. */
    public record PhaseInfo(DesignPhase phase, String label, int budgetMinutes)
    {
    }

    /** Focus topics to suggest beyond the categories: a catalog-picked type suggests what its catalog covers. */
    private List<String> suggestedTopics(RoundType type)
    {
        return switch (type)
        {
            case STANDARD -> List.of();
            case CODING -> Concept.focusTopics();
            case SYSTEM_DESIGN -> designs.suggestedTopics();
        };
    }

    /** In declaration order, {@link RoundType#STANDARD} (the default) first. */
    @GetMapping
    public List<RoundTypeResponse> list()
    {
        return Arrays.stream(RoundType.values()).map(t ->
        {
            RoundType.RoundFormat f = t.format();
            return new RoundTypeResponse(t, f.label(), f.summary(), f.unit(), f.units(), f.minQuestions(),
                    f.maxQuestions(), f.defaultQuestions(props.maxQuestions()), f.minutesPerQuestion(), f.openEndedFollowUps(), f.planning(),
                    f.topicCategories(), suggestedTopics(t), f.phases().stream()
                            .map(p -> new PhaseInfo(p, p.label(), p.budgetMinutes())).toList());
        }).toList();
    }
}
