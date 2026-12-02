package com.mockinterviewer.starter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.company.CompanyDtos.CompanyRequest;
import com.mockinterviewer.company.CompanyDtos.CompanyResponse;
import com.mockinterviewer.company.CompanyService;
import com.mockinterviewer.interviewer.InterviewerDtos.InterviewerRequest;
import com.mockinterviewer.interviewer.InterviewerService;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * On a fresh install (no companies at all), adds the starter companies from {@code app.starter.companies} (the big
 * tech companies, each with a roster of fictional interviewers) so a new user can start an interview straight away.
 * It never runs again once any company exists, so deleting a starter company is permanent. Blank turns it off.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class StarterCompanies implements ApplicationRunner
{

    private final CompanyService companies;
    private final InterviewerService interviewers;
    private final ObjectMapper json;
    @Value("${app.starter.companies:}")
    private final Resource starterFile;

    /** One company of the starter file, with its interviewers. */
    record StarterCompany(String name, String industry, String description, String interviewFocus, String logoUrl,
            List<StarterInterviewer> interviewers)
    {
    }

    record StarterInterviewer(String name, String title, int yearsOfExperience, String expertise, String background,
            String voice)
    {
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException
    {
        if (starterFile == null || !starterFile.exists() || !companies.list().isEmpty())
        {
            return;
        }
        List<StarterCompany> starters;
        try (InputStream in = starterFile.getInputStream())
        {
            starters = parse(in, json);
        }
        int people = 0;
        for (StarterCompany s : starters)
        {
            CompanyResponse c = companies.create(new CompanyRequest(s.name(), s.industry(), s.description(),
                    s.interviewFocus(), s.logoUrl()));
            for (StarterInterviewer i : s.interviewers())
            {
                interviewers.create(new InterviewerRequest(i.name(), i.title(), i.yearsOfExperience(), i.expertise(),
                        i.background(), i.voice(), c.id()));
                people++;
            }
        }
        log.info("Added {} starter companies with {} interviewers", starters.size(), people);
    }

    static List<StarterCompany> parse(InputStream in, ObjectMapper json) throws IOException
    {
        return List.of(json.readValue(in, StarterCompany[].class));
    }
}
