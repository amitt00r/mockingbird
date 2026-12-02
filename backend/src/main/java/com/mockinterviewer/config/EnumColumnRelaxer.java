package com.mockinterviewer.config;

import java.sql.DatabaseMetaData;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Keeps enum columns open to new constants. On H2, Hibernate creates an {@code @Enumerated(STRING)} column as a
 * native {@code ENUM('A', 'B')} type (or, mapped as VARCHAR, with a {@code CHECK (col IN ('A', 'B'))}), and
 * {@code ddl-auto: update} never changes an existing column, so a constant added later (such as
 * {@code RoundType.SYSTEM_DESIGN}) is rejected on insert. After the schema update and before any startup task
 * writes, this turns every ENUM column of the app's schema into VARCHAR and drops those enum CHECK constraints;
 * Hibernate still refuses unknown names when it reads them. Runs on every start (new tables get the same DDL) and
 * does nothing on other databases or when there is nothing to change.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class EnumColumnRelaxer implements SmartInitializingSingleton
{

    public static final int VARCHAR_LENGTH = 64;
    /**
     * The clause Hibernate writes for an enum column, as H2 stores it: {@code "COLUMN" IN('A', 'B')}, or
     * {@code "COLUMN" = 'A'} for a single constant.
     */
    public static final Pattern ENUM_CHECK = Pattern.compile("^\"[A-Z0-9_]+\" (IN\\('[^)]*\\)|= '[^']*')$");

    private final JdbcTemplate jdbc;

    @Override
    public void afterSingletonsInstantiated()
    {
        if (!isH2())
        {
            return;
        }
        int changed = 0;
        for (Map<String, Object> column : jdbc.queryForList("select table_name, column_name "
                + "from information_schema.columns where table_schema = 'PUBLIC' and data_type = 'ENUM'"))
        {
            jdbc.execute("alter table " + quote(column.get("TABLE_NAME")) + " alter column "
                    + quote(column.get("COLUMN_NAME")) + " set data type varchar(" + VARCHAR_LENGTH + ")");
            changed++;
        }
        List<Map<String, Object>> checks = jdbc.queryForList("select tc.table_name, tc.constraint_name, "
                + "cc.check_clause from information_schema.table_constraints tc "
                + "join information_schema.check_constraints cc on cc.constraint_schema = tc.constraint_schema "
                + "and cc.constraint_name = tc.constraint_name "
                + "where tc.table_schema = 'PUBLIC' and tc.constraint_type = 'CHECK'");
        for (Map<String, Object> check : checks)
        {
            if (ENUM_CHECK.matcher(String.valueOf(check.get("CHECK_CLAUSE")).strip()).matches())
            {
                jdbc.execute("alter table " + quote(check.get("TABLE_NAME")) + " drop constraint "
                        + quote(check.get("CONSTRAINT_NAME")));
                changed++;
            }
        }
        if (changed > 0)
        {
            log.info("Opened {} enum column(s)/constraint(s) to new values", changed);
        }
    }

    private boolean isH2()
    {
        String product = jdbc.execute((java.sql.Connection c) ->
        {
            DatabaseMetaData meta = c.getMetaData();
            return meta.getDatabaseProductName();
        });
        return "H2".equalsIgnoreCase(product);
    }

    /** Names come from the information schema; quoting keeps their exact case. */
    private static String quote(Object name)
    {
        return '"' + String.valueOf(name).replace("\"", "\"\"") + '"';
    }
}
