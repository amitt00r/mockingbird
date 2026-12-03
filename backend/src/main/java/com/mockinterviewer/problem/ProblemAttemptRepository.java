package com.mockinterviewer.problem;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProblemAttemptRepository extends JpaRepository<ProblemAttempt, Long>
{

    /** Every attempt by one candidate, newest first, with its problem. */
    @Query("select a from ProblemAttempt a join fetch a.problem where a.candidateId = :id order by a.attemptedAt desc")
    List<ProblemAttempt> findByCandidate(@Param("id") Long candidateId);

    /** Links attempts recorded before candidates existed to the candidate of their interview. */
    @Modifying
    @Query("update ProblemAttempt a set a.candidateId = :candidateId where a.interviewId in :ids")
    void assignCandidate(@Param("candidateId") Long candidateId, @Param("ids") Collection<Long> interviewIds);

    boolean existsByInterviewId(Long interviewId);

    @Modifying
    @Query("delete from ProblemAttempt a where a.interviewId in :ids")
    void deleteByInterviewIds(@Param("ids") Collection<Long> interviewIds);
}
