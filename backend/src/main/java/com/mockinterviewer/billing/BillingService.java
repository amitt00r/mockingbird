package com.mockinterviewer.billing;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.AiUsageContext;
import com.mockinterviewer.ai.AiUsageContext.Tag;
import com.mockinterviewer.ai.AiUsageListener;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.UsageSource;
import com.mockinterviewer.billing.BillingDtos.ActionUsage;
import com.mockinterviewer.billing.BillingDtos.DayUsage;
import com.mockinterviewer.billing.BillingDtos.InterviewUsage;
import com.mockinterviewer.billing.BillingDtos.InterviewUsageDetail;
import com.mockinterviewer.billing.BillingDtos.ModelUsage;
import com.mockinterviewer.billing.BillingDtos.NikolaiUsage;
import com.mockinterviewer.billing.BillingDtos.SourceUsage;
import com.mockinterviewer.billing.BillingDtos.Totals;
import com.mockinterviewer.billing.BillingDtos.UsageDashboard;
import com.mockinterviewer.common.BadRequestException;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The AI token ledger: records every AI response's usage (as the providers' {@link AiUsageListener}), attributed by
 * the caller's {@link AiUsageContext} tag, and serves the billing dashboard and each interview's usage. Records
 * outlive their interviews.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class BillingService implements AiUsageListener
{

    public static final int MAX_DAYS = 366;

    private final AiUsageRepository records;
    private final Clock clock;
    private final PlatformTransactionManager transactionManager;

    /**
     * Records one response in its own transaction, so it stays even when the request that made it fails later (the
     * tokens were spent). The record is built before that transaction (reading the caller's entities in the caller's
     * session). Failing to record is logged, never passed on: billing must not break an interview.
     */
    @Override
    public void used(AiAction action, String provider, String model, TokenUsage usage)
    {
        try
        {
            Tag tag = AiUsageContext.current();
            AiUsageRecord record = new AiUsageRecord(clock.instant(), today(), tag == null ? UsageSource.OTHER
                    : tag.source(), action, provider, model, usage);
            if (tag != null)
            {
                attribute(record, tag);
            }
            AiUsageRecord saved = newTransaction().execute(status -> records.save(record));
            if (saved != null && tag != null && tag.interview() != null && tag.interview().getId() == null)
            {
                tag.interview().getUnlinkedUsageRecords().add(saved.getId());
            }
        }
        catch (RuntimeException e)
        {
            log.warn("Could not record AI usage of {} ({}, {}): {}", action, model, usage, e.toString());
        }
    }

    private TransactionTemplate newTransaction()
    {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private static void attribute(AiUsageRecord record, Tag tag)
    {
        record.setConversationId(tag.conversationId());
        Interview interview = tag.interview();
        if (interview != null)
        {
            link(record, interview);
        }
        if (tag.question() != null || tag.turn() != null)
        {
            InterviewQuestion question = tag.question() != null ? tag.question() : tag.turn().getPlannedQuestion();
            record.linkToQuestion(question == null ? null : question.getId(),
                    question == null ? null : question.getPosition(), tag.turn() == null ? null : tag.turn().getId());
        }
    }

    private static void link(AiUsageRecord record, Interview interview)
    {
        Long original = interview.getRetakeOf() != null ? interview.getRetakeOf().getId() : interview.getId();
        record.linkTo(interview.getId(), original, interview.getAttempt(), label(interview),
                interview.getRoundType().name());
    }

    /** "Acme · Backend Engineer", or the round type when there's no role. */
    static String label(Interview interview)
    {
        String what = interview.getTargetRole() != null ? interview.getTargetRole()
                : interview.getRoundName() != null ? interview.getRoundName()
                : interview.getRoundType().format().label();
        return interview.getCompany() == null ? what : interview.getCompany().getName() + " · " + what;
    }

    /** Gives the records written while {@code interview} was being started its id, now that it has been saved. */
    @Transactional
    public void linkStartedInterview(Interview interview)
    {
        List<Long> ids = interview.getUnlinkedUsageRecords();
        if (ids.isEmpty())
        {
            return;
        }
        records.findAllById(ids).forEach(r -> link(r, interview));
        ids.clear();
    }

    /** Keeps the records of deleted interviews, marked as deleted. */
    @Transactional
    public void interviewsDeleted(Collection<Long> interviewIds)
    {
        if (!interviewIds.isEmpty())
        {
            records.markInterviewsDeleted(interviewIds);
        }
    }

    /** Usage over the last {@code days} days, today included. */
    @Transactional(readOnly = true)
    public UsageDashboard dashboard(int days)
    {
        if (days < 1 || days > MAX_DAYS)
        {
            throw new BadRequestException("Choose between 1 and " + MAX_DAYS + " days.");
        }
        LocalDate to = today();
        LocalDate from = to.minusDays(days - 1L);
        List<AiUsageRecord> all = records.findByUsageDateBetweenOrderByOccurredAt(from, to);
        List<AiUsageRecord> nikolai = all.stream().filter(r -> r.getSource() == UsageSource.NIKOLAI).toList();
        return new UsageDashboard(from, to, Totals.of(all), days(all, from, to), sources(all), models(all),
                actions(all), interviews(all), new NikolaiUsage(Totals.of(nikolai),
                        nikolai.stream().map(AiUsageRecord::getConversationId).filter(Objects::nonNull).distinct()
                                .count(), models(nikolai)));
    }

    /** One interview attempt's usage, for its report. */
    @Transactional(readOnly = true)
    public InterviewUsageDetail forInterview(Long interviewId)
    {
        List<AiUsageRecord> all = records.findByInterviewIdOrderByOccurredAt(interviewId);
        return new InterviewUsageDetail(interviewId, Totals.of(all), models(all), actions(all),
                tokensBy(all, AiUsageRecord::getQuestionId), tokensBy(all, AiUsageRecord::getTurnId));
    }

    private LocalDate today()
    {
        return LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
    }

    static List<DayUsage> days(List<AiUsageRecord> all, LocalDate from, LocalDate to)
    {
        Map<LocalDate, List<AiUsageRecord>> byDay = all.stream()
                .collect(Collectors.groupingBy(AiUsageRecord::getUsageDate));
        List<DayUsage> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1))
        {
            List<AiUsageRecord> day = byDay.getOrDefault(d, List.of());
            days.add(new DayUsage(d, tokens(day, UsageSource.INTERVIEW), tokens(day, UsageSource.NIKOLAI),
                    day.stream().filter(r -> r.getSource() == UsageSource.PROBLEM_CATALOG
                            || r.getSource() == UsageSource.OTHER).mapToLong(r -> r.usage().totalTokens()).sum(),
                    day.size()));
        }
        return days;
    }

    private static long tokens(List<AiUsageRecord> records, UsageSource source)
    {
        return records.stream().filter(r -> r.getSource() == source).mapToLong(r -> r.usage().totalTokens()).sum();
    }

    private static List<SourceUsage> sources(List<AiUsageRecord> all)
    {
        return grouped(all, AiUsageRecord::getSource).entrySet().stream()
                .map(e -> new SourceUsage(e.getKey(), Totals.of(e.getValue()))).toList();
    }

    private static List<ModelUsage> models(List<AiUsageRecord> all)
    {
        return grouped(all, r -> r.getProvider() + "\n" + r.getModel()).values().stream()
                .map(rs -> new ModelUsage(rs.getFirst().getProvider(), rs.getFirst().getModel(), Totals.of(rs)))
                .sorted(Comparator.comparingLong((ModelUsage m) -> m.totals().totalTokens()).reversed())
                .toList();
    }

    private static List<ActionUsage> actions(List<AiUsageRecord> all)
    {
        return grouped(all, AiUsageRecord::getAction).entrySet().stream()
                .map(e -> new ActionUsage(e.getKey(), Totals.of(e.getValue())))
                .sorted(Comparator.comparingLong((ActionUsage a) -> a.totals().totalTokens()).reversed())
                .toList();
    }

    /** Interview attempts, most recently used first; calls of interviews that never started form one row. */
    private static List<InterviewUsage> interviews(List<AiUsageRecord> all)
    {
        List<AiUsageRecord> interviewCalls = all.stream().filter(r -> r.getSource() == UsageSource.INTERVIEW)
                .toList();
        Map<Long, List<AiUsageRecord>> byInterview = new LinkedHashMap<>();
        interviewCalls.forEach(r -> byInterview.computeIfAbsent(r.getInterviewId(), k -> new ArrayList<>()).add(r));
        return byInterview.entrySet().stream().map(e ->
        {
            AiUsageRecord last = e.getValue().getLast();
            return new InterviewUsage(e.getKey(), last.getOriginalInterviewId(), last.getAttempt(),
                    e.getKey() == null ? "Interviews that didn't start" : last.getInterviewLabel(),
                    last.getRoundType(), last.isInterviewDeleted(), last.getOccurredAt(), Totals.of(e.getValue()));
        }).sorted(Comparator.comparing(InterviewUsage::lastUsedAt).reversed()).toList();
    }

    private static <K> Map<K, List<AiUsageRecord>> grouped(List<AiUsageRecord> all,
            Function<AiUsageRecord, K> key)
    {
        Map<K, List<AiUsageRecord>> map = new LinkedHashMap<>();
        all.forEach(r -> map.computeIfAbsent(key.apply(r), k -> new ArrayList<>()).add(r));
        return map;
    }

    private static Map<Long, Long> tokensBy(List<AiUsageRecord> all, Function<AiUsageRecord, Long> key)
    {
        Map<Long, Long> map = new LinkedHashMap<>();
        all.stream().filter(r -> key.apply(r) != null)
                .forEach(r -> map.merge(key.apply(r), r.usage().totalTokens(), Long::sum));
        return map;
    }
}
