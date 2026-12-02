package com.mockinterviewer.config;

import com.mockinterviewer.ai.InterviewAi;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:enumrelaxer;DB_CLOSE_DELAY=-1")
@RequiredArgsConstructor
class EnumColumnRelaxerTest
{

    private final JdbcTemplate jdbc;
    private final EnumColumnRelaxer relaxer;

    @MockitoBean InterviewAi ai;

    @Test
    void startupLeavesNoEnumColumnsOrEnumChecks()
    {
        assertThat(enumColumns()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from information_schema.check_constraints "
                + "where constraint_schema = 'PUBLIC' and check_clause like '%IN(%'", Integer.class)).isZero();
    }

    @Test
    void aColumnCreatedBeforeAConstantExistedAcceptsItAfterTheNextStart()
    {
        // As in a database created before SYSTEM_DESIGN existed.
        jdbc.execute("create table legacy_round (id int primary key, round_type enum('CODING', 'STANDARD'), "
                + "mode varchar(20) check (\"MODE\" in ('PANEL')))");
        assertThatThrownBy(() -> jdbc.update("insert into legacy_round values (1, 'SYSTEM_DESIGN', 'PANEL')"))
                .hasMessageContaining("Value not permitted");

        relaxer.afterSingletonsInstantiated();

        jdbc.update("insert into legacy_round values (1, 'SYSTEM_DESIGN', 'ONE_ON_ONE')");
        assertThat(jdbc.queryForObject("select round_type from legacy_round", String.class)).isEqualTo("SYSTEM_DESIGN");
        assertThat(enumColumns()).isZero();
        jdbc.execute("drop table legacy_round");
    }

    private Integer enumColumns()
    {
        return jdbc.queryForObject("select count(*) from information_schema.columns "
                + "where table_schema = 'PUBLIC' and data_type = 'ENUM'", Integer.class);
    }
}
