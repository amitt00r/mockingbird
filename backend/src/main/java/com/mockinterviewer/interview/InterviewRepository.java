package com.mockinterviewer.interview;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InterviewRepository extends JpaRepository<Interview, Long>
{

    // Don't add "turns" here: fetch-joining it alongside "interviewers" multiplies each turn by the panel size.
    @EntityGraph(attributePaths = {"company", "interviewers", "candidate"})
    @Query("select i from Interview i where i.status in :statuses order by i.startedAt desc")
    List<Interview> findByStatusIn(@Param("statuses") List<InterviewStatus> statuses);

    @EntityGraph(attributePaths = {"company", "interviewers", "candidate"})
    @Query("select i from Interview i where i.status in :statuses and i.candidate.id = :candidateId "
            + "order by i.startedAt desc")
    List<Interview> findByStatusInAndCandidate(@Param("statuses") List<InterviewStatus> statuses,
            @Param("candidateId") Long candidateId);

    List<Interview> findByRetakeOfOrderByAttempt(Interview original);

    List<Interview> findByCandidateOrderByStartedAtDesc(com.mockinterviewer.candidate.Candidate candidate);

    /** Interviews from before candidates, newest first: the startup backfill links them. */
    List<Interview> findByCandidateIsNullOrderByStartedAtDesc();

    /** Rows of [candidate id, number of interviews]. */
    @Query("select i.candidate.id, count(i) from Interview i where i.candidate is not null group by i.candidate.id")
    List<Object[]> countByCandidate();

    /**
     * The interview with its row locked until the transaction ends (SELECT ... FOR UPDATE), for requests that move
     * it forward (answer, skip, end): a second one waits up to the database's lock timeout, then fails, instead of
     * being applied to the state the first leaves behind.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Interview i where i.id = :id")
    java.util.Optional<Interview> findByIdForUpdate(@Param("id") Long id);

    /** The most recently started interview, if any. */
    java.util.Optional<Interview> findFirstByOrderByStartedAtDesc();

    /** The most recently started interview with one of these statuses: the assistant's default report. */
    java.util.Optional<Interview> findFirstByStatusInOrderByStartedAtDesc(List<InterviewStatus> statuses);

    java.util.Optional<Interview> findFirstByCandidate_IdAndStatusInOrderByStartedAtDesc(Long candidateId,
            List<InterviewStatus> statuses);

    java.util.Optional<Interview> findFirstByCandidate_IdOrderByStartedAtDesc(Long candidateId);

    @Query("select coalesce(max(i.attempt), 1) from Interview i where i.retakeOf = :original")
    int maxAttempt(@Param("original") Interview original);
}
