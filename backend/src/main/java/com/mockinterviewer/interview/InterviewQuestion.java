package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.interviewer.Interviewer;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import java.util.ArrayList;
import java.util.List;

/**
 * One main question in an interview's plan, written up front when the interview starts. The plan fixes which
 * questions are asked, in what order and by whom; follow-ups are generated live and hang off a planned question
 * through {@link InterviewTurn#getPlannedQuestion()}. Reattempts copy the plan, so they ask the same questions.
 */
@Entity
public class InterviewQuestion
{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Interview interview;

    /** 1-based; position 1 is the candidate's introduction unless the interview skips it ({@code Interview.hasIntroduction}). */
    private int position;
    @ManyToOne(optional = false)
    private Interviewer askedBy;

    /** Short label, e.g. "Introduction" or "System design: rate limiter". Null on backfilled legacy rows. */
    private String topic;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String text;

    /**
     * Standard rounds: the {@code TopicCatalog} topics the question tests (1-3, main first, the slot's focus topic
     * first), which the progress dashboard groups by. Empty for other round types, the introduction and rows from
     * before categories existed.
     */
    @Convert(converter = TopicListConverter.class)
    @Column(length = 200)
    private List<String> categories = new ArrayList<>();

    /** The candidate is expected to sketch the answer on the whiteboard (e.g. system design). Nullable for ddl-auto. */
    private Boolean whiteboard;

    /** The candidate is expected to write code in this language (the room opens the code editor); null otherwise. */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private CodeLanguage codeLanguage;

    /**
     * Coding rounds: the full problem shown beside the code editor (statement, examples, constraints, signature);
     * {@link #text} is then only what the interviewer says. Null for other questions and older coding rounds.
     */
    @Convert(converter = CodingProblemConverter.class)
    @Column(columnDefinition = "TEXT")
    private CodingProblem problem;

    /**
     * Coding rounds: the catalog problem ({@code problem.Problem}) this question poses, by id; null for other
     * questions and for problems that aren't in the catalog. Attempts are recorded against it.
     */
    private Long catalogProblemId;

    /**
     * System design rounds: the catalog problem this question poses, with the interviewer's brief (a copy, so later
     * catalog edits don't change it); {@link #text} is what the interviewer says. Null for other questions.
     */
    @Convert(converter = DesignProblemConverter.class)
    @Column(columnDefinition = "TEXT")
    private DesignProblem design;

    /**
     * How well the candidate answered this question overall (0-10), main answer and follow-ups together; set when
     * the interview is scored (0 when skipped), null when not reached or on interviews scored before it existed.
     * The interview's total is computed from these.
     */
    private Integer overallScore;

    /** Why the question got its overall score; null when skipped, not reached or on older interviews. */
    @Column(columnDefinition = "TEXT")
    private String overallFeedback;

    /** "Ask AI" model answer and reading list; null until the candidate asks for it. */
    @Embedded
    private StudyGuideNotes studyGuide;

    protected InterviewQuestion()
    {
    }

    void recordStudyGuide(StudyGuideNotes notes)
    {
        this.studyGuide = notes;
    }

    /** The stored guide, if the candidate has asked for one. */
    public StudyGuideNotes getStudyGuide()
    {
        return StudyGuideNotes.present(studyGuide) ? studyGuide : null;
    }

    InterviewQuestion(Interview interview, int position, Interviewer askedBy, String topic, String text,
            boolean whiteboard, CodeLanguage codeLanguage)
    {
        this.interview = interview;
        this.position = position;
        this.askedBy = askedBy;
        this.topic = topic;
        this.text = text;
        this.whiteboard = whiteboard;
        this.codeLanguage = codeLanguage;
    }

    void recordOverall(Integer score, String feedback)
    {
        this.overallScore = score;
        this.overallFeedback = feedback;
    }

    InterviewQuestion categorize(List<String> categories)
    {
        this.categories = new ArrayList<>(categories == null ? List.of() : categories);
        return this;
    }

    public List<String> getCategories() { return categories == null ? List.of() : List.copyOf(categories); }

    InterviewQuestion attachProblem(CodingProblem problem)
    {
        this.problem = problem;
        return this;
    }

    InterviewQuestion attachDesign(DesignProblem design)
    {
        this.design = design;
        return this;
    }

    InterviewQuestion linkCatalog(Long problemId)
    {
        this.catalogProblemId = problemId;
        return this;
    }

    public Long getId() { return id; }

    public Interview getInterview() { return interview; }

    public int getPosition() { return position; }

    public Interviewer getAskedBy() { return askedBy; }

    public String getTopic() { return topic; }

    public String getText() { return text; }

    public boolean isWhiteboard() { return Boolean.TRUE.equals(whiteboard); }

    public CodeLanguage getCodeLanguage() { return codeLanguage; }

    public CodingProblem getProblem() { return problem; }

    public Long getCatalogProblemId() { return catalogProblemId; }

    public DesignProblem getDesign() { return design; }

    public Integer getOverallScore() { return overallScore; }

    public String getOverallFeedback() { return overallFeedback; }
}
