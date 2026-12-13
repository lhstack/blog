package com.blog.infrastructure.storage;

import com.blog.domain.common.DomainException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.DriverManager;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
public final class SqliteRestoreArchive {
    private static final long MAX_EXPANDED_BYTES = 2L * 1024 * 1024 * 1024;
    private static final int MAX_ENTRIES = 100_000;
    private final Path dataDir;
    private final String databaseType;

    public SqliteRestoreArchive(@Value("${blog.data-dir:./data}") String dataDir,
                                @Value("${blog.database.type:sqlite}") String databaseType) {
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        this.databaseType = databaseType;
    }

    public synchronized RestorePlan stage(MultipartFile archive, boolean confirm) {
        if (!confirm) throw DomainException.invalid("恢复备份需要显式确认");
        requireSqlite();
        if (archive.isEmpty()) throw DomainException.invalid("请选择备份 ZIP 文件");
        Path root = dataDir.resolve(".restore-staging");
        Path pending = root.resolve("PENDING");
        if (Files.exists(pending)) throw DomainException.conflict("已有待应用的恢复任务，请先重启应用或人工检查");
        String id = UUID.randomUUID().toString();
        Path stage = root.resolve(id);
        Path payload = stage.resolve("payload");
        try {
            Files.createDirectories(payload.resolve("attachments"));
            Files.createDirectories(payload.resolve("background-music"));
            long expanded = extract(archive.getInputStream(), payload);
            Path database = payload.resolve("blog.db");
            verifyDatabase(database);
            Files.writeString(stage.resolve("PENDING"), id);
            Files.createDirectories(root);
            Files.move(stage.resolve("PENDING"), pending, StandardCopyOption.ATOMIC_MOVE);
            return new RestorePlan(id, "PENDING_RESTART", expanded);
        } catch (DomainException exception) {
            deleteTree(stage);
            throw exception;
        } catch (IOException exception) {
            deleteTree(stage);
            throw new UncheckedIOException("备份校验或暂存失败", exception);
        }
    }

    private long extract(InputStream source, Path payload) throws IOException {
        Set<String> names = new HashSet<>();
        long expanded = 0;
        int entries = 0;
        boolean databaseFound = false;
        try (var zip = new ZipInputStream(source)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw DomainException.invalid("备份包含过多文件");
                String name = entry.getName();
                if (!safeName(name) || !names.add(name)) throw DomainException.invalid("备份包含非法或重复路径");
                if (entry.isDirectory()) continue;
                Path target = payload.resolve(name).normalize();
                if (!target.startsWith(payload)) throw DomainException.invalid("备份路径越界");
                Files.createDirectories(target.getParent());
                try (var output = Files.newOutputStream(target)) {
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        expanded += read;
                        if (expanded > MAX_EXPANDED_BYTES) throw DomainException.invalid("备份解压后超过 2 GB");
                        output.write(buffer, 0, read);
                    }
                }
                databaseFound |= name.equals("blog.db");
                zip.closeEntry();
            }
        }
        if (!databaseFound) throw DomainException.invalid("备份中缺少 blog.db");
        return expanded;
    }

    private static boolean safeName(String name) {
        if (name == null || name.isBlank() || name.startsWith("/") || name.contains("\\") || name.contains(":") ||
                name.codePoints().anyMatch(Character::isISOControl) ||
                java.util.Arrays.asList(name.split("/")).contains("..")) return false;
        Path normalized = Path.of(name).normalize();
        if (normalized.startsWith("..") || normalized.toString().equals(".")) return false;
        String path = normalized.toString().replace('\\', '/');
        return path.equals("blog.db") || path.startsWith("attachments/") || path.startsWith("background-music/")
                || path.equals("attachments") || path.equals("background-music");
    }

    private static void verifyDatabase(Path database) throws IOException {
        if (!Files.isRegularFile(database) || Files.size(database) < 100) {
            throw DomainException.invalid("备份数据库文件不存在或不完整");
        }
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement();
             var integrity = statement.executeQuery("PRAGMA integrity_check")) {
            if (!integrity.next() || !"ok".equalsIgnoreCase(integrity.getString(1))) {
                throw DomainException.invalid("SQLite integrity_check 未通过");
            }
            try (var tables = statement.executeQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table' " +
                    "AND name IN ('blog_article','blog_attachment')")) {
                if (!tables.next() || tables.getInt(1) != 2) throw DomainException.invalid("备份缺少博客核心数据表");
            }
        } catch (java.sql.SQLException exception) {
            throw DomainException.invalid("备份不是有效的 SQLite 数据库");
        }
    }

    private void requireSqlite() {
        if (!"sqlite".equals(databaseType)) throw DomainException.invalid("备份恢复目前仅支持 SQLite 数据库");
    }

    public static void activatePending(Path configuredDataDir) {
        Path root = configuredDataDir.resolve(".restore-staging");
        Path pending = root.resolve("PENDING");
        if (!Files.isRegularFile(pending)) return;
        Path stage;
        try {
            String id = Files.readString(pending).strip();
            if (!id.matches("[0-9a-fA-F-]{36}")) throw new IOException("恢复任务标识无效");
            stage = root.resolve(id).normalize();
            if (!stage.startsWith(root) || !Files.isRegularFile(stage.resolve("payload/blog.db"))) {
                throw new IOException("待恢复数据不完整");
            }
            Path payload = stage.resolve("payload");
            Path previous = stage.resolve("previous");
            Files.createDirectories(previous);
            String[] targets = {"blog.db", "blog.db-wal", "blog.db-shm", "attachments", "background-music"};
            Set<String> movedCurrent = new HashSet<>();
            Set<String> installed = new HashSet<>();
            try {
                for (String name : targets) {
                    Path current = configuredDataDir.resolve(name);
                    if (Files.exists(current)) {
                        Files.move(current, previous.resolve(name), StandardCopyOption.ATOMIC_MOVE);
                        movedCurrent.add(name);
                    }
                }
                for (String name : new String[]{"blog.db", "attachments", "background-music"}) {
                    Files.move(payload.resolve(name), configuredDataDir.resolve(name), StandardCopyOption.ATOMIC_MOVE);
                    installed.add(name);
                }
                Files.deleteIfExists(pending);
            } catch (IOException exception) {
                for (String name : installed) deleteTree(configuredDataDir.resolve(name));
                for (String name : movedCurrent) {
                    Path saved = previous.resolve(name);
                    if (Files.exists(saved)) Files.move(saved, configuredDataDir.resolve(name), StandardCopyOption.ATOMIC_MOVE);
                }
                throw exception;
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("启动时应用 SQLite 恢复包失败；原数据保留在恢复暂存目录", exception);
        }
    }

    private static void deleteTree(Path root) {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        } catch (IOException exception) {
            throw new UncheckedIOException("清理恢复暂存文件失败", exception);
        }
    }

    public record RestorePlan(String restoreId, String status, long expandedBytes) {}
}
