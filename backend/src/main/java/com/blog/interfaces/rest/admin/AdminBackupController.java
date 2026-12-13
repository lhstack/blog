package com.blog.interfaces.rest.admin;

import com.blog.domain.common.DomainException;
import com.blog.infrastructure.storage.SqliteBackupArchive;
import com.blog.infrastructure.storage.SqliteRestoreArchive;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.file.Files;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/admin/backups")
public class AdminBackupController {
    private final SqliteBackupArchive backups;
    private final SqliteRestoreArchive restores;

    public AdminBackupController(SqliteBackupArchive backups, SqliteRestoreArchive restores) {
        this.backups = backups;
        this.restores = restores;
    }

    @PostMapping("/restore")
    public SqliteRestoreArchive.RestorePlan restore(
            @RequestPart("file") MultipartFile file,
            @org.springframework.web.bind.annotation.RequestParam boolean confirm) {
        return restores.stage(file, confirm);
    }

    @PostMapping
    public ResponseEntity<StreamingResponseBody> create(@org.springframework.web.bind.annotation.RequestParam boolean confirm) {
        if (!confirm) throw DomainException.invalid("创建备份需要显式确认");
        Path archive = backups.create();
        String filename = archive.getFileName().toString();
        StreamingResponseBody body = output -> {
            try {
                Files.copy(archive, output);
            } finally {
                Files.deleteIfExists(archive);
            }
        };
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(body);
    }
}
