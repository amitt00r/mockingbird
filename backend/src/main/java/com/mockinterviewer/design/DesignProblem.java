package com.mockinterviewer.design;

import java.util.List;

/**
 * A system design problem from the catalog ({@code designs/catalog.json}), written by us: what the interviewer says
 * to pose it ({@code prompt}, deliberately open) and the interviewer's brief, which the candidate never sees during
 * the interview. The brief keeps the interviewer's answers to clarifying questions consistent (the same scale
 * numbers every time) and says what a good design covers. A copy is stored on each question that poses it, so a
 * later edit to the catalog doesn't change past interviews.
 *
 * @param aliases        other names candidates use for it ("tinyurl", "whatsapp"), so a round can ask for it by name
 * @param description    what the system is and what it is known for exercising, for the catalog browser (never
 *                       the answer)
 * @param topics         System Design topics from the topic catalog it exercises, for focus-topic matching
 * @param companies      company tags (lower case, letters and digits), as in the coding catalog
 * @param functional     the features in scope, as the interviewer would confirm them
 * @param outOfScope     features to rule out if asked
 * @param scale          the numbers to give when asked (users, traffic, read/write ratio, sizes, retention)
 * @param nonFunctional  latency, availability, consistency and other constraints
 * @param components     the parts a sound high-level design usually has
 * @param deepDives      areas worth a deep dive, each "Area: what a strong answer covers"
 * @param pitfalls       common mistakes and red flags for this problem
 */
public record DesignProblem(String slug, String title, List<String> aliases, String description, String prompt,
        List<String> topics,
        List<String> companies,
        List<String> functional, List<String> outOfScope, List<String> scale, List<String> nonFunctional,
        List<String> components, List<String> deepDives, List<String> pitfalls)
{

    public DesignProblem
    {
        aliases = orEmpty(aliases);
        topics = orEmpty(topics);
        companies = orEmpty(companies);
        functional = orEmpty(functional);
        outOfScope = orEmpty(outOfScope);
        scale = orEmpty(scale);
        nonFunctional = orEmpty(nonFunctional);
        components = orEmpty(components);
        deepDives = orEmpty(deepDives);
        pitfalls = orEmpty(pitfalls);
    }

    /** What the candidate may see while the interview is running: the title and the prompt, no brief. */
    public DesignProblem forCandidate()
    {
        return new DesignProblem(slug, title, List.of(), description, prompt, topics, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of());
    }

    private static List<String> orEmpty(List<String> list)
    {
        return list == null ? List.of() : List.copyOf(list);
    }
}
