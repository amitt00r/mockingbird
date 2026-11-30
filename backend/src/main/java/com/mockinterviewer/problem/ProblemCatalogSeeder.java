package com.mockinterviewer.problem;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** On startup, seeds the problem catalog from its file, before other startup work that links problems to it. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class ProblemCatalogSeeder implements ApplicationRunner {

    private final ProblemService problems;

    ProblemCatalogSeeder(ProblemService problems) {
        this.problems = problems;
    }

    @Override
    public void run(ApplicationArguments args) {
        problems.seedCatalog();
    }
}
