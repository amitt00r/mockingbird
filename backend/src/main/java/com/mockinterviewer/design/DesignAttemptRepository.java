package com.mockinterviewer.design;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DesignAttemptRepository extends JpaRepository<DesignAttempt, Long>
{

    List<DesignAttempt> findByCandidateIdOrderByAttemptedAtDesc(Long candidateId);

    /** Links attempts recorded before candidates existed to the candidate of their interview. */
    @Modifying
    @Query("update DesignAttempt a set a.candidateId = :candidateId where a.interviewId in :ids")
    void assignCandidate(@Param("candidateId") Long candidateId, @Param("ids") Collection<Long> interviewIds);

    boolean existsByInterviewId(Long interviewId);

    @Modifying
    @Query("delete from DesignAttempt a where a.interviewId in :ids")
    void deleteByInterviewIds(@Param("ids") Collection<Long> interviewIds);
}
