package com.blog.infrastructure.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqliteRestoreArchiveTest {
    @TempDir Path tempDir;

    @Test
    void validatesStagesAndAppliesRestoreOnlyAtStartupUsingDisposableData() throws Exception {
        Path data = tempDir.resolve("site-data");
        Files.createDirectories(data);
        Path activeDatabase = data.resolve("blog.db");
        createDatabase(activeDatabase, "current");
        Files.createDirectories(data.resolve("attachments"));
        Files.writeString(data.resolve("attachments/old.txt"), "old");

        Path backupDatabase = tempDir.resolve("backup.db");
        createDatabase(backupDatabase, "restored");
        byte[] zipBytes = archive(backupDatabase);
        var upload = new MockMultipartFile("file", "backup.zip", "application/zip", zipBytes);
        var service = new SqliteRestoreArchive(data.toString(), "sqlite");

        assertThatThrownBy(() -> service.stage(upload, false)).hasMessageContaining("显式确认");
        var staged = service.stage(upload, true);
        assertThat(staged.status()).isEqualTo("PENDING_RESTART");
        assertThat(readValue(activeDatabase)).isEqualTo("current");
        assertThat(Files.exists(data.resolve(".restore-staging/PENDING"))).isTrue();

        SqliteRestoreArchive.activatePending(data);
        assertThat(readValue(activeDatabase)).isEqualTo("restored");
        assertThat(Files.exists(data.resolve("attachments/new.txt"))).isTrue();
        assertThat(Files.exists(data.resolve("attachments/old.txt"))).isFalse();
        assertThat(Files.exists(data.resolve(".restore-staging/PENDING"))).isFalse();
        assertThat(Files.exists(data.resolve(".restore-staging").resolve(staged.restoreId())
                .resolve("previous/blog.db"))).isTrue();
    }

    @Test
    void rejectsArchivePathTraversalBeforeSchedulingRestore() throws Exception {
        Path database = tempDir.resolve("backup.db");
        createDatabase(database, "x");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("../outside.txt"));
            zip.write("no".getBytes());
            zip.closeEntry();
        }
        var upload = new MockMultipartFile("file", "bad.zip", "application/zip", bytes.toByteArray());
        var service = new SqliteRestoreArchive(tempDir.resolve("data").toString(), "sqlite");
        assertThatThrownBy(() -> service.stage(upload, true)).hasMessageContaining("非法或重复路径");
        assertThat(Files.exists(tempDir.resolve("outside.txt"))).isFalse();
    }

    private static void createDatabase(Path path, String value) throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + path);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE blog_article(id INTEGER PRIMARY KEY)");
            statement.execute("CREATE TABLE blog_attachment(id TEXT PRIMARY KEY)");
            statement.execute("CREATE TABLE restore_marker(value TEXT NOT NULL)");
            statement.execute("INSERT INTO restore_marker VALUES ('" + value + "')");
        }
    }

    private static String readValue(Path database) throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var result = connection.createStatement().executeQuery("SELECT value FROM restore_marker")) {
            return result.next() ? result.getString(1) : "";
        }
    }

    private byte[] archive(Path database) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("blog.db"));
            Files.copy(database, zip);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("attachments/new.txt"));
            zip.write("new".getBytes());
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("background-music/new.mp3"));
            zip.write("new music".getBytes());
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
