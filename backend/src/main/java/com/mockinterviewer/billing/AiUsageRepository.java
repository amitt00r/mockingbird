package com.mockinterviewer.billing;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AiUsageRepository extends JpaRepository<AiUsageRecord, Long>
{

    List<AiUsageRecord> findByUsageDateBetweenOrderByOccurredAt(LocalDate from, LocalDate to);

    List<AiUsageRecord> findByInterviewIdOrderByOccurredAt(Long interviewId);

    @Modifying
    @Query("update AiUsageRecord r set r.interviewDeleted = true where r.interviewId in :ids")
    int markInterviewsDeleted(Collection<Long> ids);
}
