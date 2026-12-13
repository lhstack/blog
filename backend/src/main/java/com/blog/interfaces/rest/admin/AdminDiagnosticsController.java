package com.blog.interfaces.rest.admin;

import com.blog.application.site.DiagnosticsService;
import com.blog.interfaces.rest.support.InMemoryRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "后台-诊断", description = "站点运行状态")
@RestController
@RequestMapping("/api/admin/diagnostics")
public class AdminDiagnosticsController {
    private final DiagnosticsService diagnosticsService;
    private final InMemoryRateLimiter rateLimiter;

    public AdminDiagnosticsController(DiagnosticsService diagnosticsService, InMemoryRateLimiter rateLimiter) {
        this.diagnosticsService = diagnosticsService;
        this.rateLimiter = rateLimiter;
    }

    @Operation(summary = "健康与存储诊断")
    @GetMapping
    public DiagnosticsView current() {
        var storage = diagnosticsService.current();
        var limiter = rateLimiter.snapshot();
        return new DiagnosticsView(storage.database(), storage.databaseType(), storage.attachmentCount(),
                storage.attachmentBytes(), storage.musicBytes(), storage.usableBytes(), storage.totalBytes(),
                storage.checkedAt(), limiter.loginFailureAttempts(), limiter.rateLimitedRequests(), limiter.activeKeys());
    }

    public record DiagnosticsView(String database, String databaseType, long attachmentCount,
                                  long attachmentBytes, long musicBytes, long usableBytes, long totalBytes,
                                  String checkedAt, long loginFailureAttempts, long rateLimitedRequests,
                                  int activeRateLimitKeys) {}
}
