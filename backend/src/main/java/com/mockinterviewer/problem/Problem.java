package com.mockinterviewer.problem;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * One entry of the coding problem catalog (master data seeded from {@code problems/catalog.json}): a classic
 * problem by name, difficulty, concepts and the companies known to ask it. Its {@link ProblemDefinition} (our
 * own statement, examples, signature, tests and reference solution) is written by the AI the first time the
 * problem is picked and reused by every later interview; it lives in its own table so selection, which reads the
 * whole catalog, stays light.
 */
@Entity
public class Problem
{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 100)
    private String slug;
    @Column(nullable = false, length = 150)
    private String title;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Difficulty difficulty;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ProblemKind kind;

    /** The first concept listed in the catalog: what a round spreads over and the question's topic label. */
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private Concept mainConcept;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "problem_concept", joinColumns = @JoinColumn(name = "problem_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "concept", length = 32)
    private Set<Concept> concepts = EnumSet.noneOf(Concept.class);
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "problem_company", joinColumns = @JoinColumn(name = "problem_id"))
    @Column(name = "company_tag", length = 40)
    private Set<String> companies = new HashSet<>();

    protected Problem()
    {
    }

    Problem(String slug)
    {
        this.slug = slug;
    }

    /** Copies the catalog fields (the definition and its state are kept). */
    void update(String title, Difficulty difficulty, ProblemKind kind, Concept mainConcept, Set<Concept> concepts,
            Set<String> companies)
    {
        this.title = title;
        this.mainConcept = mainConcept;
        this.difficulty = difficulty;
        this.kind = kind;
        this.concepts.clear();
        this.concepts.addAll(concepts);
        this.companies.clear();
        this.companies.addAll(companies);
    }

    public Long getId() { return id; }

    public String getSlug() { return slug; }

    public String getTitle() { return title; }

    public Difficulty getDifficulty() { return difficulty; }

    public ProblemKind getKind() { return kind; }

    public Set<Concept> getConcepts() { return concepts; }

    public Set<String> getCompanies() { return companies; }

    public Concept getMainConcept() { return mainConcept; }
}
