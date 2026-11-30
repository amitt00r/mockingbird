package com.mockinterviewer.interview;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * On startup (after the problem catalog is seeded), gives pre-planning interviews a plan
 * ({@link InterviewService#backfillLegacyPlans()}) and links earlier coding rounds to the problem catalog
 * ({@link InterviewService#backfillProblemAttempts()}).
 */
@Component
class LegacyPlanBackfill implements ApplicationRunner {

    private final InterviewService interviews;

    LegacyPlanBackfill(InterviewService interviews) {
        this.interviews = interviews;
    }

    @Override
    public void run(ApplicationArguments args) {
        interviews.backfillLegacyPlans();
        interviews.backfillProblemAttempts();
    }
}
