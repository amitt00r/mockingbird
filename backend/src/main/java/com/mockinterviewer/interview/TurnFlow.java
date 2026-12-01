package com.mockinterviewer.interview;

import com.mockinterviewer.ai.AiOutputs.CodeEditor;
import com.mockinterviewer.ai.AiOutputs.NextAction;
import com.mockinterviewer.ai.AiOutputs.TurnDecision;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.ai.InterviewAi.PhaseStatus;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.config.AiProperties;
import com.mockinterviewer.interviewer.Interviewer;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * One answered turn's step through the state machine. Code owns the structure, Claude the content: the AI scores
 * the answer and asks for an action, {@link #resolveAction} (and {@link DesignFlow} for system design phases) keeps
 * it legal, and the token cap can end the interview. Runs inside {@link InterviewService}'s transaction and touches
 * no repository.
 */
@Component
class TurnFlow {

    private static final Logger log = LoggerFactory.getLogger(TurnFlow.class);

    private final InterviewAi ai;
    private final AiProperties props;
    private final CodeEvaluation code;
    private final InterviewCompletion completion;

    TurnFlow(InterviewAi ai, AiProperties props, CodeEvaluation code, InterviewCompletion completion) {
        this.ai = ai;
        this.props = props;
        this.code = code;
        this.completion = completion;
    }

    /**
     * Moves the interview on from the answer just recorded on {@code current}: the AI scores it and picks the next
     * step among those code allows (a follow-up from whoever asked the question, the plan's next question, or the
     * end with the final evaluation). {@code rechecked} are the earlier check inputs the revised code already ran on.
     */
    void advance(Interview interview, InterviewTurn current, List<String> rechecked) {
        boolean followUpAllowed = interview.followUpsOnCurrentQuestion() < interview.maxFollowUps(props.maxFollowUps());
        Optional<InterviewQuestion> next = interview.nextPlannedQuestion();
        // Follow-ups come from whoever asked the planned question being discussed.
        Interviewer followUpSpeaker = interview.currentQuestion().map(InterviewQuestion::getAskedBy)
                .orElse(current.getAskedBy());

        if (current.getPlannedQuestion() != null && current.getPlannedQuestion().getDesign() != null) {
            answerDesign(interview, current, followUpSpeaker, followUpAllowed, next);
            return;
        }

        Optional<InterviewTurn> checkable = code.checkableCode(interview, current);
        TurnDecision decision = ai.nextTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(),
                checkable.isPresent());
        if (checkable.isPresent() && code.runChecks(current, checkable.get(), decision.inputsToCheck(), rechecked)) {
            // The interviewer wanted to see what the code does on some inputs before replying: let it decide again
            // with the real outputs in the transcript instead of its guess.
            decision = ai.nextTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(), false);
        }
        current.recordEvaluation(Values.clamp(decision.score(), 0, 10), decision.feedback());
        logAnswered(interview, current);

        NextAction action = overTokenBudget(interview) ? NextAction.END
                : resolveAction(decision.nextAction(), followUpAllowed, next.isPresent());
        switch (action) {
            case FOLLOW_UP -> interview.askFollowUp(followUpSpeaker, requireQuestion(decision), decision.whiteboard(),
                    decision.whiteboard() ? null : CodeEditor.language(decision.code()));
            case NEXT_QUESTION -> interview.ask(next.orElseThrow());
            case END -> completion.finish(interview);
        }
    }

    /**
     * A system design answer: Claude scores it and runs the phase (told which phase the problem is in and how long
     * it has run), and {@link DesignFlow} keeps the phases in order, writing the transition itself when it has to
     * move the problem on.
     */
    private void answerDesign(Interview interview, InterviewTurn current, Interviewer followUpSpeaker,
            boolean followUpAllowed, Optional<InterviewQuestion> next) {
        DesignFlow.Status status = DesignFlow.status(interview, Instant.now());
        TurnDecision decision = ai.nextDesignTurn(interview, followUpSpeaker, followUpAllowed, next.isPresent(),
                new PhaseStatus(status.phase(), status.secondsInPhase()));
        current.recordEvaluation(Values.clamp(decision.score(), 0, 10), decision.feedback());
        logAnswered(interview, current);
        DesignFlow.Step step = DesignFlow.resolve(decision, status, followUpAllowed, next.isPresent(),
                ThreadLocalRandom.current());
        if (overTokenBudget(interview)) {
            completion.finish(interview);
            return;
        }
        if (step.phase() != status.phase()) {
            log.info("Interview {} design problem moves to {} after {}{}", interview.getId(), step.phase(),
                    Values.seconds(status.secondsInPhase()), step.question() != null ? " (moved on by code)" : "");
        }
        switch (step.action()) {
            case FOLLOW_UP -> interview.askDesignFollowUp(followUpSpeaker,
                    step.question() != null ? step.question() : requireQuestion(decision), step.whiteboard(),
                    step.phase());
            case NEXT_QUESTION -> interview.ask(next.orElseThrow());
            case END -> completion.finish(interview);
        }
    }

    /**
     * Whether the interview's AI calls have used up {@code app.ai.max-tokens-per-interview}; then the answer just
     * scored is its last and the final evaluation follows. A backstop against a runaway discussion, not a budget.
     */
    private boolean overTokenBudget(Interview interview) {
        long cap = props.maxTokensPerInterview();
        long used = interview.getAiUsage().totalTokens();
        if (cap <= 0 || used < cap) {
            return false;
        }
        log.warn("Interview {} used {} AI tokens, over the cap of {}: ending it with the final evaluation",
                interview.getId(), used, cap);
        return true;
    }

    /** Claude must choose from the allowed actions; if it doesn't, fall back to the natural next step. */
    static NextAction resolveAction(NextAction requested, boolean followUpAllowed, boolean nextQuestionAllowed) {
        if (requested == NextAction.FOLLOW_UP && followUpAllowed) {
            return NextAction.FOLLOW_UP;
        }
        return nextQuestionAllowed ? NextAction.NEXT_QUESTION : NextAction.END;
    }

    private static String requireQuestion(TurnDecision decision) {
        String q = decision.nextQuestion();
        if (q == null || q.isBlank()) {
            throw new AiResponseException("The AI did not provide the follow-up question. Please resubmit your answer.");
        }
        return q.strip();
    }

    private static void logAnswered(Interview interview, InterviewTurn turn) {
        log.info("Interview {} question {}{} answered in {}, score {}/10", interview.getId(), turn.getSequence(),
                turn.isFollowUp() ? " (follow-up)" : "", Values.seconds(turn.getResponseSeconds()), turn.getScore());
    }
}
