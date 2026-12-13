package com.blog.application.article;

import com.blog.domain.article.Article;
import com.blog.domain.common.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "blog.site.typewriter-zone=Asia/Shanghai")
class ArticleEditorialIntegrationTest {
    @TempDir static Path data;

    @DynamicPropertySource
    static void isolatedStorage(DynamicPropertyRegistry registry) {
        registry.add("blog.data-dir", () -> data.toString());
        registry.add("blog.database.type", () -> "sqlite");
    }

    @Autowired ArticleApplicationService articles;
    @Autowired ArticleOperationsService operations;
    @Autowired ScheduledArticlePublisher scheduler;

    @Test
    void concurrentEditsWithTheSameVersionCreateExactlyOneRevision() throws Exception {
        var created = articles.create(command("before"));
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(edit(created.id(), created.lockVersion(), "first", gate));
            var second = pool.submit(edit(created.id(), created.lockVersion(), "second", gate));
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
        }
        var saved = articles.adminDetail(created.id());
        assertThat(saved.lockVersion()).isEqualTo(1);
        assertThat(saved.content()).isIn("first", "second");
        assertThat(articles.versions(created.id())).singleElement().satisfies(revision ->
                assertThat(articles.version(created.id(), revision.id()).content()).isEqualTo("before"));

        articles.update(created.id(), command(saved.content()), saved.lockVersion(), null);
        assertThat(articles.versions(created.id())).hasSize(2);
    }

    @Test
    void schedulerUsesSiteZoneAndRechecksCanceledOrMovedSchedules() {
        var due = articles.create(command("scheduled"));
        var canceled = articles.create(command("canceled"));
        var moved = articles.create(command("moved"));
        LocalDateTime scheduledAt = LocalDateTime.parse("2099-06-01T08:00:00");
        Instant boundary = Instant.parse("2099-06-01T00:00:00Z");
        operations.set(due.id(), scheduledAt, "Series", 2);
        operations.set(canceled.id(), scheduledAt, null, null);
        operations.set(moved.id(), scheduledAt, null, null);
        scheduler.publishDueAt(boundary.minusSeconds(1));
        assertThat(articles.adminDetail(due.id()).status()).isEqualTo(Article.Status.DRAFT.name());

        operations.set(canceled.id(), null, null, null);
        operations.set(moved.id(), scheduledAt.plusHours(1), "Series", 3);
        // 模拟已经从扫描中取到 ID，实际发布前被取消或改期。
        articles.publishScheduled(canceled.id(), scheduledAt);
        articles.publishScheduled(moved.id(), scheduledAt);
        scheduler.publishDueAt(boundary);
        scheduler.publishDueAt(boundary);
        assertThat(articles.adminDetail(canceled.id()).status()).isEqualTo(Article.Status.DRAFT.name());
        assertThat(articles.adminDetail(moved.id()).status()).isEqualTo(Article.Status.DRAFT.name());
        assertThat(operations.get(moved.id()).scheduledAt()).isEqualTo("2099-06-01 09:00:00");
        var result = articles.adminDetail(due.id());
        assertThat(result.status()).isEqualTo(Article.Status.PUBLISHED.name());
        assertThat(result.lockVersion()).isEqualTo(1);
        assertThat(operations.get(due.id()).scheduledAt()).isNull();
        assertThat(operations.get(due.id()).series()).isEqualTo("Series");
        assertThat(operations.get(due.id()).seriesOrder()).isEqualTo(2);

        articles.publish(moved.id(), false);
        articles.withdraw(moved.id());
        scheduler.publishDueAt(boundary.plusSeconds(3600));
        assertThat(articles.adminDetail(moved.id()).status()).isEqualTo(Article.Status.DRAFT.name());
    }

    private Callable<String> edit(Long id, long version, String text, CyclicBarrier gate) {
        return () -> {
            gate.await(10, TimeUnit.SECONDS);
            try {
                articles.update(id, command(text), version, null);
                return "OK";
            } catch (DomainException ex) {
                return ex.code();
            }
        };
    }

    private static ArticleCommand command(String text) {
        return new ArticleCommand("Editorial example", null, text, null, null, List.of(), false);
    }
}
