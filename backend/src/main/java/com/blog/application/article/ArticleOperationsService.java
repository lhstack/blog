package com.blog.application.article;

import com.blog.domain.article.ArticleOperations;
import com.blog.domain.article.ArticleRepository;
import com.blog.domain.common.DomainException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class ArticleOperationsService {
    private static final DateTimeFormatter SCHEDULE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final ArticleRepository articles;

    public ArticleOperationsService(ArticleRepository articles) {
        this.articles = articles;
    }

    @Transactional
    public ArticleOperations set(Long id, LocalDateTime scheduledAt, String series, Integer seriesOrder) {
        if (series != null && (series.isBlank() || series.length() > 120)) throw DomainException.invalid("系列名称须为 1–120 个字符");
        if (seriesOrder != null && seriesOrder < 0) throw DomainException.invalid("系列顺序不能小于 0");
        var article = articles.findForMutation(id).orElseThrow(() -> DomainException.notFound("文章不存在"));
        if (scheduledAt != null && article.isPublished()) throw DomainException.conflict("已发布文章不能设置定时发布时间");
        var operations = new ArticleOperations(scheduledAt == null ? null : scheduledAt.format(SCHEDULE_FORMAT), series, seriesOrder);
        articles.replaceOperations(id, operations);
        return operations;
    }

    public ArticleOperations get(Long id) {
        return articles.findOperations(id);
    }
}
