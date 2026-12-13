package com.blog.infrastructure.storage;

import org.springframework.beans.factory.annotation.Value;
import com.blog.domain.common.DomainException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Component
public final class SqliteBackupArchive {
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private final JdbcTemplate jdbc;
    private final Path dataDir;
    private final String databaseType;

    public SqliteBackupArchive(JdbcTemplate jdbc, @Value("${blog.database.type:sqlite}") String databaseType,
                              @Value("${blog.data-dir:./data}") String dataDir) {
        this.jdbc = jdbc;
        this.databaseType = databaseType;
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
    }

    public Path create() {
        if (!"sqlite".equals(databaseType)) {
            throw DomainException.invalid("内置备份目前仅支持 SQLite 数据库，请使用 MySQL/PostgreSQL 自带备份工具");
        }
        try {
            Path outputDir = dataDir.resolve("backups");
            Files.createDirectories(outputDir);
            String stamp = LocalDateTime.now().format(FILE_TIME);
            Path snapshot = Files.createTempFile(outputDir, "snapshot-", ".db");
            Path archive = Files.createTempFile(outputDir, "blog-backup-" + stamp + "-", ".zip");
            try {
                Files.deleteIfExists(snapshot);
                String destination = snapshot.toString().replace("'", "''");
                jdbc.execute("VACUUM INTO '" + destination + "'");
                try (var file = Files.newOutputStream(archive); var zip = new ZipOutputStream(file)) {
                    addFile(zip, snapshot, "blog.db");
                    addDirectory(zip, dataDir.resolve("attachments"), "attachments");
                    addDirectory(zip, dataDir.resolve("background-music"), "background-music");
                }
                return archive;
            } finally {
                Files.deleteIfExists(snapshot);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("创建 SQLite 备份失败", exception);
        }
    }

    private static void addDirectory(ZipOutputStream zip, Path directory, String entryRoot) throws IOException {
        if (!Files.isDirectory(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                addFile(zip, path, entryRoot + "/" + directory.relativize(path).toString().replace('\\', '/'));
            }
        }
    }

    private static void addFile(ZipOutputStream zip, Path file, String entryName) throws IOException {
        zip.putNextEntry(new ZipEntry(entryName));
        Files.copy(file, zip);
        zip.closeEntry();
    }
}
