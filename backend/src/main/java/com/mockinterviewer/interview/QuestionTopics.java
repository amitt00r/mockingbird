package com.mockinterviewer.interview;

import com.mockinterviewer.design.DesignService;
import com.mockinterviewer.problem.Concept;
import com.mockinterviewer.topic.TopicCatalog;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;

/**
 * The fixed-list topics ("categories") a main question counts under, so the same problem lands in the same topics
 * however the round was set up. Used by the dashboard ({@code ProgressCalculator}) and the report's scores by topic
 * ({@link InterviewDtos.TopicResult}).
 */
@UtilityClass
public class QuestionTopics
{

    /**
     * What decides a question's categories: its stored topic label, its stored categories (standard rounds), the
     * catalog problem's main concept (coding), the design problem's catalog topics (system design) and the round's
     * focus topics.
     */
    public record QuestionFacts(String topic, List<String> categories, Concept mainConcept, List<String> designTopics,
            List<String> focusTopics)
    {
    }

    /**
     * The fixed-list topics a question counts under, so the same problem lands in the same rows however the round
     * was set up. Coding: the catalog problem's main concept's topic, one per question (older rows without a
     * catalog problem map a stored concept label, else keep their topic). System design: every catalog topic of the
     * problem except the one all problems share. Standard: the categories chosen when it was planned; questions
     * from before them keep a topic that is a focus topic or catalog topic, else none (the dashboard shows those as "Other").
     */
    public static List<String> categories(RoundType type, QuestionFacts q)
    {
        String topic = q.topic() == null || q.topic().isBlank() ? null : q.topic();
        List<String> stored = topic == null ? List.of() : List.of(topic);
        return switch (type)
        {
            case CODING ->
            {
                Concept main = q.mainConcept() != null ? q.mainConcept() : Concept.byLabel(topic).orElse(null);
                yield main != null ? List.of(main.topic()) : stored;
            }
            case SYSTEM_DESIGN ->
            {
                List<String> tags = q.designTopics() == null ? List.of() : q.designTopics().stream()
                        .filter(t -> !t.equals(DesignService.EVERY_PROBLEM_TOPIC))
                        .toList();
                yield tags.isEmpty() ? stored : tags;
            }
            case STANDARD ->
            {
                if (q.categories() != null && !q.categories().isEmpty())
                {
                    yield q.categories();
                }
                boolean focus = topic != null && q.focusTopics() != null && q.focusTopics().stream()
                        .anyMatch(f -> TopicCatalog.key(TopicCatalog.canonical(f))
                                .equals(TopicCatalog.key(TopicCatalog.canonical(topic))));
                yield focus || TopicCatalog.isCatalogTopic(topic) ? stored : List.of();
            }
        };
    }

    /**
     * {@link #categories(RoundType, QuestionFacts)} for one of an interview's questions; {@code mainConcepts} maps
     * catalog problem ids to their main concept.
     */
    public static List<String> categories(Interview i, InterviewQuestion q, Map<Long, Concept> mainConcepts)
    {
        QuestionFacts facts = new QuestionFacts(q.getTopic(), q.getCategories(), q.getCatalogProblemId() == null ? null : mainConcepts.get(q.getCatalogProblemId()),
                q.getDesign() == null ? null : q.getDesign().topics(), i.getFocusTopics());
        return categories(i.getRoundType(), facts);
    }
}
