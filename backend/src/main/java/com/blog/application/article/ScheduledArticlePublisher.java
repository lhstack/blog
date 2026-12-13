package com.blog.application.article;

import com.blog.domain.article.ArticleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
public final class ScheduledArticlePublisher {
    private static final Logger log = LoggerFactory.getLogger(ScheduledArticlePublisher.class);
    private final ArticleRepository repository;
    private final ArticleApplicationService articles;
    private final ZoneId zone;
    private volatile boolean ready;

    public ScheduledArticlePublisher(ArticleRepository repository, ArticleApplicationService articles,
                                     @Value("${blog.site.typewriter-zone:Asia/Shanghai}") String zone) {
        this.repository = repository;
        this.articles = articles;
        this.zone = ZoneId.of(zone);
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        ready = true;
    }

    @Scheduled(fixedDelay = 30_000)
    public void publishDue() {
        if (ready) publishDueAt(Instant.now());
    }

    void publishDueAt(Instant instant) {
        var cutoff = LocalDateTime.ofInstant(instant, zone);
        for (Long id : repository.findDueIds(cutoff, 50)) {
            try {
                articles.publishScheduled(id, cutoff);
            } catch (RuntimeException exception) {
                log.error("定时发布文章 {} 失败，保留计划供下次重试", id, exception);
            }
        }
    }
}
