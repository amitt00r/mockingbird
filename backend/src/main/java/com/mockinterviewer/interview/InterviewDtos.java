package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.design.DesignProblem;
import com.mockinterviewer.interviewer.Interviewer;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.mockinterviewer.topic.TopicCatalog;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

public final class InterviewDtos
{

    private InterviewDtos()
    {
    }

    private static Long originalIdOf(Interview i)
    {
        return i.isReattempt() ? i.getRetakeOf().getId() : null;
    }

    /**
     * {@code responseSeconds} is the browser's measure of how long the candidate took; optional. {@code answer} may
     * be empty when a {@code whiteboard} or {@code code} is sent. {@code turnId} is the waiting turn being answered,
     * optional: with it, a repeated request is answered with the current state instead of answering the next
     * question, and an out-of-date one gets 409.
     */
    public record AnswerRequest(Long turnId, @Size(max = 20000) String answer,
            @Min(0) @Max(86_400) Integer responseSeconds, @Valid WhiteboardRequest whiteboard,
            @Valid CodeRequest code)
    {
    }

    /** The code editor's contents at submit time. */
    public record CodeRequest(@NotNull CodeLanguage language,
            @NotBlank @Size(max = TurnCode.MAX_SOURCE_CHARS) String source)
    {
    }

    /**
     * Code submitted with an answer; for a coding problem, also how it did against the problem's tests when it was
     * submitted ({@code testsPassed}/{@code testsTotal} null when they didn't run, e.g. a compile error, whose
     * {@code testSummary} says so).
     */
    public record CodeResponse(CodeLanguage language, String source, Integer testsPassed, Integer testsTotal,
            String testSummary)
    {

        static CodeResponse from(InterviewTurn t)
        {
            TurnCode code = t == null ? null : t.getCode();
            return code == null ? null : new CodeResponse(code.getLanguage(), code.getSource(), code.getTestsPassed(),
                    code.getTestsTotal(), code.getTestSummary());
        }
    }

    /**
     * The whiteboard at submit time: {@code png} is base64 (Spring decodes it into bytes), {@code scene} the
     * Excalidraw scene JSON, {@code outline} the browser's text summary of its labels and arrows.
     */
    public record WhiteboardRequest(@NotNull byte[] png, String scene, String outline)
    {
    }

    /** {@code turnId}: the waiting turn being skipped, optional, as for {@link AnswerRequest}. */
    public record SkipRequest(Long turnId, @Min(0) @Max(86_400) Integer responseSeconds)
    {
    }

    /** An interviewer as interviews show them; {@code yearsOfExperience} lets the UI pick an age-appropriate face. */
    public record InterviewerRef(Long id, String name, String title, int yearsOfExperience, String voice, String photoUrl)
    {

        static InterviewerRef from(Interviewer i)
        {
            return new InterviewerRef(i.getId(), i.getName(), i.getTitle(), i.getYearsOfExperience(), i.getVoice(),
                    i.getPhotoUrl());
        }
    }

    public record TurnResponse(
            Long id, int sequence, InterviewerRef askedBy, String question, boolean followUp, String answer,
            boolean skipped, Integer score, String feedback, Instant askedAt, Instant answeredAt,
            Integer responseSeconds, StudyGuideResponse studyGuide, boolean whiteboardRequested,
            String whiteboardUrl, CodeLanguage codeRequested, CodeResponse code, DesignPhase phase)
    {

        static TurnResponse from(InterviewTurn t)
        {
            return new TurnResponse(t.getId(), t.getSequence(), InterviewerRef.from(t.getAskedBy()), t.getQuestion(),
                    t.isFollowUp(), t.getAnswer(), t.isSkipped(), t.getScore(), t.getFeedback(), t.getAskedAt(),
                    t.getAnsweredAt(), t.getResponseSeconds(), StudyGuideResponse.from(t.getStudyGuide()),
                    t.isWhiteboardRequested(), whiteboardUrlOf(t), t.getCodeRequested(), CodeResponse.from(t),
                    t.getPhase());
        }
    }

    /** Where the browser fetches the PNG of a turn's whiteboard; null when the candidate didn't draw. */
    static String whiteboardUrlOf(InterviewTurn t)
    {
        return t == null || !t.hasWhiteboard() ? null
                : "/api/interviews/" + t.getInterview().getId() + "/turns/" + t.getId() + "/whiteboard.png";
    }

    public record StudyTopicDto(String topic, String reason)
    {
    }

    /** "Ask AI" coaching for a main question or follow-up: a model answer and what to read up on. */
    public record StudyGuideResponse(String modelAnswer, List<StudyTopicDto> studyTopics)
    {

        static StudyGuideResponse from(StudyGuideNotes notes)
        {
            return notes == null ? null : new StudyGuideResponse(notes.getModelAnswer(), notes.getStudyTopics().stream()
                    .map(t -> new StudyTopicDto(t[0], t[1])).toList());
        }
    }

    /** Where a planned question stands in this attempt. */
    public enum QuestionStatus { ANSWERED, SKIPPED, CURRENT, NOT_ATTEMPTED }

    /**
     * A planned question with this attempt's outcome: its main answer and any follow-ups, and the overall score for
     * the whole discussion (null until the interview is scored, and on interviews scored before it existed).
     * {@code mainTurnId} is the turn that asked it (null until asked), e.g. for its tokens in the billing usage.
     */
    public record QuestionResult(
            Long id, int position, String topic, String question, InterviewerRef askedBy, QuestionStatus status,
            String answer, Integer score, String feedback, Integer responseSeconds, List<TurnResponse> followUps,
            StudyGuideResponse studyGuide, String whiteboardUrl, CodeLanguage codeLanguage, CodeResponse code,
            CodingProblem problem, Integer overallScore, String overallFeedback,
            DesignProblem design, Long mainTurnId)
    {

        static List<QuestionResult> from(Interview i)
        {
            return i.getPlan().stream().map(q ->
            {
                List<InterviewTurn> turns = i.getTurns().stream()
                        .filter(t -> t.getPlannedQuestion() != null && q.getId().equals(t.getPlannedQuestion().getId()))
                        .toList();
                InterviewTurn main = turns.stream().filter(t -> !t.isFollowUp()).findFirst().orElse(null);
                List<TurnResponse> followUps = turns.stream()
                        .filter(t -> t.isFollowUp() && (t.isResolved() || isPending(i, t)))
                        .map(TurnResponse::from).toList();
                return new QuestionResult(q.getId(), q.getPosition(), q.getTopic(), q.getText(),
                        InterviewerRef.from(q.getAskedBy()), status(i, main),
                        main == null ? null : main.getAnswer(), main == null ? null : main.getScore(),
                        main == null || main.isSkipped() ? null : main.getFeedback(),
                        main == null ? null : main.getResponseSeconds(), followUps, StudyGuideResponse.from(q.getStudyGuide()),
                        whiteboardUrlOf(main), q.getCodeLanguage(), CodeResponse.from(main), q.getProblem() == null ? null : q.getProblem().forCandidate(),
                        q.getOverallScore(), q.getOverallFeedback(),
                        designFor(i, q), main == null ? null : main.getId());
            }).toList();
        }

        /** The design problem; its interviewer brief only once the interview has ended. */
        private static DesignProblem designFor(Interview i, InterviewQuestion q)
        {
            DesignProblem d = q.getDesign();
            return d == null || i.getStatus() != InterviewStatus.IN_PROGRESS ? d : d.forCandidate();
        }

        private static QuestionStatus status(Interview i, InterviewTurn main)
        {
            if (main == null || main.isDropped())
            {
                return QuestionStatus.NOT_ATTEMPTED;
            }
            if (main.isAnswered())
            {
                return QuestionStatus.ANSWERED;
            }
            if (main.isSkipped())
            {
                return QuestionStatus.SKIPPED;
            }
            return isPending(i, main) ? QuestionStatus.CURRENT : QuestionStatus.NOT_ATTEMPTED;
        }

        private static boolean isPending(Interview i, InterviewTurn t)
        {
            return i.pendingTurn().map(p -> p == t).orElse(false);
        }
    }

    /**
     * How the candidate did on one topic in this attempt: the round's focus topics first (as typed, even before any
     * question on them is reached), then every other topic its main questions count under ({@link QuestionTopics},
     * the same as the dashboard's), so a round without focus topics still has scores by topic. Scores (0-10) are
     * each reached question's overall score for its whole discussion ({@link Interview#questionScore}: main answer
     * and follow-ups together, skipped = 0), as on the dashboard; the average has one decimal. All null until a
     * question on the topic is scored.
     */
    public record TopicResult(String topic, int questions, int answered, int skipped,
                              Double averageScore, Integer minScore, Integer maxScore)
    {

        /** {@code categoriesOf} gives a main question's catalog topics ({@code InterviewService.detail}). */
        static List<TopicResult> from(Interview i, Function<InterviewQuestion, List<String>> categoriesOf)
        {
            Map<String, String> names = new LinkedHashMap<>();
            Map<String, List<InterviewQuestion>> byTopic = new LinkedHashMap<>();
            for (String focus : i.getFocusTopics())
            {
                String key = TopicCatalog.key(TopicCatalog.canonical(focus));
                names.putIfAbsent(key, focus);
                byTopic.computeIfAbsent(key, k -> new ArrayList<>());
            }
            for (InterviewQuestion q : i.mainPlan())
            {
                List<String> topics = new ArrayList<>();
                if (q.getTopic() != null && i.getFocusTopics().contains(q.getTopic()))
                {
                    topics.add(q.getTopic());
                }
                topics.addAll(categoriesOf.apply(q));
                Set<String> counted = new HashSet<>();
                for (String topic : topics)
                {
                    String name = TopicCatalog.canonical(topic);
                    String key = TopicCatalog.key(name);
                    if (counted.add(key))
                    {
                        names.putIfAbsent(key, name);
                        byTopic.computeIfAbsent(key, k -> new ArrayList<>()).add(q);
                    }
                }
            }
            return byTopic.entrySet().stream().map(e -> of(i, names.get(e.getKey()), e.getValue())).toList();
        }

        private static TopicResult of(Interview i, String topic, List<InterviewQuestion> questions)
        {
            List<Integer> scores = questions.stream().map(i::questionScore).filter(Objects::nonNull).toList();
            int skipped = (int) questions.stream().filter(i::questionSkipped).count();
            int answered = (int) questions.stream()
                    .filter(q -> i.getTurns().stream().anyMatch(t -> t.getPlannedQuestion() == q && t.isAnswered()))
                    .count();
            Double average = scores.isEmpty() ? null
                    : Math.round(scores.stream().mapToInt(Integer::intValue).average().orElse(0) * 10) / 10.0;
            return new TopicResult(topic, questions.size(), answered, skipped, average,
                    scores.stream().min(Integer::compare).orElse(null),
                    scores.stream().max(Integer::compare).orElse(null));
        }
    }

    public record InterviewSummary(
            Long id, Long candidateId, String candidateName, String targetRole, Long companyId, String companyName,
            InterviewMode mode,
            InterviewStatus status, Integer overallScore, List<InterviewerRef> interviewers, Instant startedAt,
            Instant completedAt, Long retakeOfId, int attempt, String companyLogoUrl, int attemptedQuestions,
            int skippedQuestions, int plannedQuestions, int answeringSeconds, Long durationSeconds,
            boolean reattemptable, String roundName, List<String> focusTopics, RoundType roundType,
            boolean introduction, int mainQuestions, int answeredMainQuestions, int plannedMinutes,
            CurrentQuestion currentQuestion, Integer scoreAcrossAttempts)
    {

        /** {@code scoreAcrossAttempts}: the interview's with its reattempts, null for a single attempt. */
        static InterviewSummary from(Interview i, Integer scoreAcrossAttempts)
        {
            return new InterviewSummary(i.getId(), i.getCandidateId(), i.getCandidateName(), i.getTargetRole(), i.getCompany().getId(),
                    i.getCompany().getName(), i.getMode(), i.getStatus(), i.getOverallScore(),
                    i.getInterviewers().stream().map(InterviewerRef::from).toList(), i.getStartedAt(),
                    i.getCompletedAt(), originalIdOf(i), i.getAttempt(), i.getCompany().getLogoUrl(),
                    i.attemptedQuestions(), i.skippedQuestions(), i.getPlannedQuestions(), i.answeringSeconds(),
                    i.durationSeconds(), i.canBeReattempted(), i.getRoundName(), List.copyOf(i.getFocusTopics()),
                    i.getRoundType(), i.hasIntroduction(), i.mainQuestions(), i.answeredMainQuestions(),
                    i.plannedMinutes(), CurrentQuestion.of(i), scoreAcrossAttempts);
        }
    }

    /**
     * Where an interview in progress stands: the main question being discussed, never a follow-up ({@code number}
     * 1-based among the main questions, 0 = the introduction), its title (coding and system design problems only;
     * null for standard questions, which have none), its text (a problem's own prompt, without the scripted lines around it; else the question as asked)
     * and the follow-ups asked on it so far. Null when the interview has ended or nothing has been asked yet.
     */
    public record CurrentQuestion(int number, String title, String question, int followUps)
    {

        static CurrentQuestion of(Interview i)
        {
            if (i.getStatus() != InterviewStatus.IN_PROGRESS)
            {
                return null;
            }
            return i.currentQuestion().map(q ->
            {
                int number = q.getPosition() - (i.hasIntroduction() ? 1 : 0);
                // Only problems have a title; a standard question's topic is a label, not a heading.
                String title = q.getProblem() != null ? q.getProblem().title()
                        : q.getDesign() != null ? q.getDesign().title() : null;
                String question = q.getProblem() != null && q.getProblem().spokenPrompt() != null
                        ? q.getProblem().spokenPrompt()
                        : q.getDesign() != null && q.getDesign().prompt() != null ? q.getDesign().prompt() : q.getText();
                return new CurrentQuestion(number, title, question, i.followUpsOnCurrentQuestion());
            }).orElse(null);
        }
    }

    /** One attempt in an interview's history, for comparing scores across reattempts. */
    public record AttemptSummary(Long id, int attempt, InterviewStatus status, Integer overallScore,
            Instant startedAt, Instant completedAt)
    {

        static AttemptSummary from(Interview i)
        {
            return new AttemptSummary(i.getId(), i.getAttempt(), i.getStatus(), i.getOverallScore(),
                    i.getStartedAt(), i.getCompletedAt());
        }
    }

    public record InterviewDetail(
            Long id, Long candidateId, String candidateName, String targetRole, Long companyId, String companyName,
            InterviewMode mode,
            InterviewStatus status, String jobDescription, List<InterviewerRef> interviewers,
            List<TurnResponse> turns, Long pendingTurnId, String resumeFileName, Integer overallScore, String summary, List<String> strengths,
            List<String> improvements, Instant startedAt, Instant completedAt, Long retakeOfId, int attempt,
            int answeringSeconds, Long durationSeconds, int attemptedQuestions, int skippedQuestions,
            int plannedQuestions, boolean reattemptable, List<QuestionResult> questions, String roundName,
            String roundDescription, List<String> focusTopics, List<TopicResult> topicResults,
            int answerPauseSeconds, RoundType roundType, boolean introduction, DesignReview designReview,
            int plannedMinutes, Integer scoreAcrossAttempts)
    {

        /**
         * {@code categoriesOf}: see {@link TopicResult#from}; {@code scoreAcrossAttempts}: the interview's with its
         * reattempts, null for a single attempt. Build it through {@code InterviewService.detail}.
         */
        static InterviewDetail from(Interview i, Function<InterviewQuestion, List<String>> categoriesOf,
                Integer scoreAcrossAttempts)
        {
            return new InterviewDetail(i.getId(), i.getCandidateId(), i.getCandidateName(), i.getTargetRole(), i.getCompany().getId(),
                    i.getCompany().getName(), i.getMode(), i.getStatus(), i.getJobDescription(),
                    i.getInterviewers().stream().map(InterviewerRef::from).toList(),
                    i.getTurns().stream().map(TurnResponse::from).toList(),
                    i.pendingTurn().map(InterviewTurn::getId).orElse(null), i.getResumeFileName(),
                    i.getOverallScore(), i.getSummary(), lines(i.getStrengths()), lines(i.getImprovements()),
                    i.getStartedAt(), i.getCompletedAt(), originalIdOf(i), i.getAttempt(), i.answeringSeconds(),
                    i.durationSeconds(), i.attemptedQuestions(), i.skippedQuestions(), i.getPlannedQuestions(),
                    i.canBeReattempted(), QuestionResult.from(i), i.getRoundName(), i.getRoundDescription(),
                    List.copyOf(i.getFocusTopics()), TopicResult.from(i, categoriesOf), i.getAnswerPauseSeconds(), i.getRoundType(),
                    i.hasIntroduction(), i.getDesignReview(), i.plannedMinutes(), scoreAcrossAttempts);
        }

        private static List<String> lines(String s)
        {
            return s == null || s.isBlank() ? List.of() : Arrays.asList(s.split("\n"));
        }
    }
}
