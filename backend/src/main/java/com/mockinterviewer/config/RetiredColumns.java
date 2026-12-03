package com.mockinterviewer.config;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Drops columns the entities no longer map. {@code ddl-auto: update} never removes a column, so a retired NOT NULL
 * column would reject every insert. After the schema update and before any startup task writes, this drops each
 * listed column (and its indexes) when it is still there; it does nothing once they are gone.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class RetiredColumns implements SmartInitializingSingleton
{

    /** Table and column, as H2 stores them: attempts were keyed by the candidate's name before candidates existed. */
    public static final List<List<String>> RETIRED = List.of(
            List.of("PROBLEM_ATTEMPT", "CANDIDATE_KEY"),
            List.of("DESIGN_ATTEMPT", "CANDIDATE_KEY"));

    private final JdbcTemplate jdbc;

    @Override
    public void afterSingletonsInstantiated()
    {
        for (List<String> retired : RETIRED)
        {
            String table = retired.get(0);
            String column = retired.get(1);
            Integer present = jdbc.queryForObject("select count(*) from information_schema.columns "
                    + "where table_schema = 'PUBLIC' and table_name = ? and column_name = ?", Integer.class, table, column);
            if (present == null || present == 0)
            {
                continue;
            }
            for (Map<String, Object> index : jdbc.queryForList("select distinct index_name from "
                    + "information_schema.index_columns where table_schema = 'PUBLIC' and table_name = ? "
                    + "and column_name = ?", table, column))
            {
                jdbc.execute("drop index if exists " + quote(index.get("INDEX_NAME")));
            }
            jdbc.execute("alter table " + quote(table) + " drop column " + quote(column));
            log.info("Dropped retired column {}.{}", table, column);
        }
    }

    private static String quote(Object name)
    {
        return '"' + String.valueOf(name).replace("\"", "\"\"") + '"';
    }
}
