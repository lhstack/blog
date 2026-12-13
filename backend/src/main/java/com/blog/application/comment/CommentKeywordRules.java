package com.blog.application.comment;

import com.blog.domain.common.DomainException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

@Service
public class CommentKeywordRules {
    private final JdbcTemplate jdbc;

    public CommentKeywordRules(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public List<String> get() {
        return jdbc.query("SELECT keywords FROM blog_comment_keyword WHERE id = 1",
                rs -> rs.next() ? parse(rs.getString(1)) : List.of());
    }

    @Transactional
    public void set(List<String> values) {
        List<String> safe = values == null ? List.of() : values.stream().map(String::strip)
                .filter(value -> !value.isBlank()).distinct().limit(100).toList();
        if (safe.stream().anyMatch(value -> value.length() > 100)) {
            throw DomainException.invalid("单个关键词不能超过 100 个字符");
        }
        boolean enabled = enabled();
        String content = String.join("\n", safe);
        jdbc.update("DELETE FROM blog_comment_keyword WHERE id = 1");
        jdbc.update("INSERT INTO blog_comment_keyword(id, keywords, enabled) VALUES (1, ?, ?)", content, enabled);
    }

    @Transactional(readOnly = true)
    public boolean enabled() {
        return jdbc.query("SELECT enabled FROM blog_comment_keyword WHERE id = 1", rs -> !rs.next() || rs.getBoolean(1));
    }

    @Transactional
    public boolean setEnabled(boolean enabled) {
        int updated = jdbc.update("UPDATE blog_comment_keyword SET enabled = ? WHERE id = 1", enabled);
        if (updated == 0) jdbc.update("INSERT INTO blog_comment_keyword(id, keywords, enabled) VALUES (1, '', ?)", enabled);
        return enabled;
    }

    public String matched(String content) {
        if (!enabled()) return null;
        String lower = content.toLowerCase(java.util.Locale.ROOT);
        return get().stream().filter(word -> lower.contains(word.toLowerCase(java.util.Locale.ROOT))).findFirst().orElse(null);
    }

    private static List<String> parse(String raw) {
        return raw == null || raw.isBlank() ? List.of() : Arrays.stream(raw.split("\\R")).toList();
    }
}
