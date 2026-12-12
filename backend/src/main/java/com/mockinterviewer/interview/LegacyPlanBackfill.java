package com.mockinterviewer.interview;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * On startup (after the problem catalog is seeded), gives interviews from before candidates a candidate
 * ({@link InterviewService#backfillCandidates()}, first, so attempts recorded below have one), gives pre-planning
 * interviews a plan
 * ({@link InterviewService#backfillLegacyPlans()}) and links earlier coding rounds to the problem catalog
 * ({@link InterviewService#backfillProblemAttempts()}), and gives reattempts their own total back
 * ({@link InterviewService#rescoreReattempts()}).
 */
@Component
@RequiredArgsConstructor
class LegacyPlanBackfill implements ApplicationRunner
{

    private final InterviewService interviews;

    @Override
    public void run(ApplicationArguments args)
    {
        interviews.backfillCandidates();
        interviews.backfillLegacyPlans();
        interviews.backfillProblemAttempts();
        interviews.rescoreReattempts();
    }
}
