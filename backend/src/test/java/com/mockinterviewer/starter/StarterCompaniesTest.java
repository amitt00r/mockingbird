package com.mockinterviewer.starter;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.company.CompanyDtos.CompanyResponse;
import com.mockinterviewer.company.CompanyService;
import com.mockinterviewer.interviewer.InterviewerService;
import com.mockinterviewer.interviewer.VoiceCatalog;
import com.mockinterviewer.starter.StarterCompanies.StarterCompany;
import java.io.InputStream;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;

/** The real starter file, as data and as seeded into an empty database. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:startercompanies;DB_CLOSE_DELAY=-1",
        "app.starter.companies=classpath:starter/companies.json"})
@RequiredArgsConstructor
class StarterCompaniesTest
{

    private final CompanyService companies;
    private final InterviewerService interviewers;
    private final StarterCompanies starter;

    @Test
    void theFileIsCompleteAndUsesCatalogVoices() throws Exception
    {
        List<StarterCompany> starters;
        try (InputStream in = getClass().getResourceAsStream("/starter/companies.json"))
        {
            starters = StarterCompanies.parse(in, new ObjectMapper());
        }

        assertThat(starters).extracting(StarterCompany::name)
                .containsExactly("Google", "Meta", "Amazon", "Apple", "Netflix");
        assertThat(starters.stream().flatMap(s -> s.interviewers().stream()).map(i -> i.name()))
                .as("interviewer names are unique").doesNotHaveDuplicates();
        assertThat(starters).allSatisfy(s ->
        {
            assertThat(s.interviewFocus()).isNotBlank().hasSizeLessThanOrEqualTo(4000);
            assertThat(s.interviewers()).hasSize(10).allSatisfy(i ->
            {
                assertThat(VoiceCatalog.find(i.voice())).as(i.voice()).isPresent();
                assertThat(i.yearsOfExperience()).isBetween(1, 40);
                assertThat(i.expertise()).isNotBlank();
                assertThat(i.background()).isNotBlank();
            });
        });
    }

    @Test
    void aFreshInstallGetsTheStarterCompaniesOnce() throws Exception
    {
        List<CompanyResponse> seeded = companies.list();
        assertThat(seeded).hasSize(5).allSatisfy(c -> assertThat(c.interviewerCount()).isEqualTo(10));
        assertThat(interviewers.list(seeded.getFirst().id())).hasSize(10);

        starter.run(new DefaultApplicationArguments());
        assertThat(companies.list()).hasSize(5);
    }
}
