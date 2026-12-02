package com.mockinterviewer.billing;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.UsageSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One AI response's token usage: when, which model, what it was for. Interviews, questions and turns are referenced
 * by id with no foreign key, and the interview's label is copied in, so the record outlives the interview: deleting
 * one only marks its records {@code interviewDeleted}. Written in its own transaction as soon as the response arrives,
 * so tokens of a request that fails afterwards are still counted.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = {@Index(columnList = "usageDate"), @Index(columnList = "interviewId")})
public class AiUsageRecord
{

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Instant occurredAt;
    /** The day in the server's time zone, for the per-day charts. */
    @Column(nullable = false)
    private LocalDate usageDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UsageSource source;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AiAction action;
    private String provider;
    @Column(nullable = false)
    private String model;
    private long inputTokens;
    private long outputTokens;
    private long cacheReadTokens;
    private long cacheWriteTokens;

    /** Null for calls outside an interview, and briefly for one being started (until {@link #linkTo}). */
    private Long interviewId;
    /** The original interview, the same as {@code interviewId} for an original: groups an interview's attempts. */
    private Long originalInterviewId;
    private Integer attempt;
    /** "Company · role or round", copied when recorded. */
    private String interviewLabel;
    private String roundType;
    private boolean interviewDeleted;
    private Long questionId;
    private Integer questionPosition;
    private Long turnId;
    private String conversationId;

    AiUsageRecord(Instant occurredAt, LocalDate usageDate, UsageSource source, AiAction action, String provider,
            String model, TokenUsage usage)
    {
        this.occurredAt = occurredAt;
        this.usageDate = usageDate;
        this.source = source;
        this.action = action;
        this.provider = provider;
        this.model = model;
        this.inputTokens = usage.inputTokens();
        this.outputTokens = usage.outputTokens();
        this.cacheReadTokens = usage.cacheReadTokens();
        this.cacheWriteTokens = usage.cacheWriteTokens();
    }

    void linkTo(Long interviewId, Long originalInterviewId, int attempt, String label, String roundType)
    {
        this.interviewId = interviewId;
        this.originalInterviewId = originalInterviewId;
        this.attempt = attempt;
        this.interviewLabel = label;
        this.roundType = roundType;
    }

    void linkToQuestion(Long questionId, Integer questionPosition, Long turnId)
    {
        this.questionId = questionId;
        this.questionPosition = questionPosition;
        this.turnId = turnId;
    }

    void setConversationId(String conversationId)
    {
        this.conversationId = conversationId;
    }

    public TokenUsage usage()
    {
        return new TokenUsage(inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens);
    }
}
