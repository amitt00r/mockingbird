package com.mockinterviewer.problem;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProblemDefinitionRepository extends JpaRepository<ProblemDefinition, Long>
{

    /** The ids of the problems that have a write-up (without loading the write-ups). */
    @Query("select d.problemId from ProblemDefinition d")
    List<Long> findAllIds();
}
