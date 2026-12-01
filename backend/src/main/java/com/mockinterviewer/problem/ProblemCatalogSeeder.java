package com.mockinterviewer.problem;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** On startup, seeds the problem catalog from its file, before other startup work that links problems to it. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
class ProblemCatalogSeeder implements ApplicationRunner
{

    private final ProblemService problems;

    @Override
    public void run(ApplicationArguments args)
    {
        problems.seedCatalog();
    }
}
