package com.blog.domain.article;

import com.blog.domain.common.PageResult;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 文章仓储。查询条件用 {@link ArticleQuery} 表达，避免应用层拼装 SQL 语义。
 */
public interface ArticleRepository {

    Optional<Article> findById(Long id);

    /** 后台详情：包含草稿。 */
    List<Article> findByIds(List<Long> ids);

    PageResult<Article> search(ArticleQuery query);

    PageResult<Article> searchPublishedByMonth(int year, int month, int page, int size);

    /** 最近发布的文章摘要，按发布时间倒序，不考虑置顶。 */
    List<ArticleFeedEntry> findLatestPublishedEntries(int limit);

    /** 站点地图仅查询已发布文章的 ID 和更新时间，不加载正文。 */
    List<PublishedLocation> findPublishedLocations(int limit);

    record PublishedLocation(Long id, LocalDateTime updatedAt) {}

    /** 事务内先锁文章行，再读取或更改该文章及其计划。 */
    Optional<Article> findForMutation(Long id);

    Article save(Article article);

    void snapshotRevision(Long id, LocalDateTime now, int retention);

    ArticleOperations findOperations(Long id);

    void replaceOperations(Long id, ArticleOperations operations);

    List<Long> findDueIds(LocalDateTime cutoff, int limit);

    boolean clearDueSchedule(Long id, LocalDateTime cutoff);

    void clearSchedule(Long id);

    void deleteOperations(Long id);

    void deleteById(Long id);

    void addViewCount(Long id);

    List<ArticleArchive> findArchives();

    long countByStatus(Article.Status status);

    long totalViewCount();

    List<Article> findRelated(Long articleId, Long categoryId, int limit);

    /** 置顶的已发布文章，按发布时间倒序。 */
    List<Article> findPinned();

    /** 上一篇（发布时间更早）。仅导航已发布文章。 */
    Optional<Article> findPrevious(Article current);

    /** 下一篇（发布时间更晚）。仅导航已发布文章。 */
    Optional<Article> findNext(Article current);
}
