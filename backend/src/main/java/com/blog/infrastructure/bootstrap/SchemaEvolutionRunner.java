package com.blog.infrastructure.bootstrap;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.Locale;

/** Adds nullable columns needed by newer application versions without touching existing content. */
@Component
public final class SchemaEvolutionRunner implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public SchemaEvolutionRunner(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        addColumnIfMissing("blog_article", "lock_version", "BIGINT NOT NULL DEFAULT 0");
        addColumnIfMissing("blog_comment", "matched_keyword", "VARCHAR(100)");
        addColumnIfMissing("blog_comment_keyword", "enabled", "BOOLEAN NOT NULL DEFAULT TRUE");
        jdbc.execute("CREATE TABLE IF NOT EXISTS blog_article_preview (token VARCHAR(64) PRIMARY KEY, " +
                "article_id BIGINT NOT NULL, expires_at VARCHAR(19) NOT NULL)");
    }

    private void addColumnIfMissing(String table, String column, String type) throws SQLException {
        try (var connection = jdbc.getDataSource().getConnection()) {
            try (var columns = connection.getMetaData().getColumns(connection.getCatalog(), null, table, null)) {
                while (columns.next()) {
                    if (column.equals(columns.getString("COLUMN_NAME").toLowerCase(Locale.ROOT))) return;
                }
            }
        }
        jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
    }
}
