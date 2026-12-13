package com.blog.domain.article;

/** 文章运营设置；scheduledAt 是站点时区的本地时间。 */
public record ArticleOperations(String scheduledAt, String series, Integer seriesOrder) {
    public static final ArticleOperations EMPTY = new ArticleOperations(null, null, null);
}
