package com.blog.application.site;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

@Service
public class DiagnosticsService {
    private final JdbcTemplate jdbc;
    private final Path dataDirectory;
    private final String databaseType;

    public DiagnosticsService(JdbcTemplate jdbc, @Value("${blog.data-dir:./data}") String dataDirectory,
                              @Value("${blog.database.type:sqlite}") String databaseType) {
        this.jdbc = jdbc;
        this.dataDirectory = Path.of(dataDirectory).toAbsolutePath().normalize();
        this.databaseType = databaseType;
    }

    public Diagnostics current() {
        Long attachments = jdbc.queryForObject("SELECT COUNT(*) FROM blog_attachment", Long.class);
        Long attachmentBytes = jdbc.queryForObject("SELECT COALESCE(SUM(size), 0) FROM blog_attachment", Long.class);
        long musicBytes = directoryBytes(dataDirectory.resolve("background-music"));
        long usableBytes;
        long totalBytes;
        try {
            FileStore store = Files.getFileStore(dataDirectory);
            usableBytes = store.getUsableSpace();
            totalBytes = store.getTotalSpace();
        } catch (IOException exception) {
            throw new UncheckedIOException("无法读取数据目录磁盘容量", exception);
        }
        return new Diagnostics("UP", databaseType, attachments == null ? 0 : attachments,
                attachmentBytes == null ? 0 : attachmentBytes, musicBytes, usableBytes, totalBytes,
                Instant.now().toString());
    }

    private static long directoryBytes(Path directory) {
        if (!Files.isDirectory(directory)) return 0;
        try (var paths = Files.walk(directory)) {
            return paths.filter(Files::isRegularFile).mapToLong(path -> {
                try { return Files.size(path); }
                catch (IOException exception) { throw new UncheckedIOException("无法读取媒体文件大小", exception); }
            }).sum();
        } catch (IOException exception) {
            throw new UncheckedIOException("无法读取媒体目录占用", exception);
        }
    }

    public record Diagnostics(String database, String databaseType, long attachmentCount,
                              long attachmentBytes, long musicBytes, long usableBytes, long totalBytes,
                              String checkedAt) {}
}
