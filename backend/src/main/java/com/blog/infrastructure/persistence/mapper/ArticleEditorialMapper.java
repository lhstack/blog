package com.blog.infrastructure.persistence.mapper;

import com.blog.domain.article.ArticleOperations;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ArticleEditorialMapper {
    // 把写锁放在事务的第一条语句，避免 SQLite 将旧的读快照升级为写事务。
    @Update("UPDATE blog_article SET lock_version = lock_version WHERE id = #{id}")
    void lockArticle(Long id);

    @Insert("""
            INSERT INTO blog_article_version(article_id, title, summary, content, cover, created_at)
            SELECT id, title, summary, content, cover, #{now} FROM blog_article WHERE id = #{id}
            """)
    void snapshotRevision(@Param("id") Long id, @Param("now") String now);

    @Select("SELECT id FROM blog_article_version WHERE article_id = #{id} ORDER BY id DESC LIMIT 1 OFFSET #{retention}")
    Long findFirstExpiredRevision(@Param("id") Long id, @Param("retention") int retention);

    @Delete("DELETE FROM blog_article_version WHERE article_id = #{id} AND id <= #{cutoff}")
    void deleteOldRevisions(@Param("id") Long id, @Param("cutoff") Long cutoff);

    @Select("SELECT scheduled_at, series, series_order FROM blog_article_operations WHERE article_id = #{id}")
    ArticleOperations findOperations(Long id);

    @Insert("""
            INSERT INTO blog_article_operations(article_id, scheduled_at, series, series_order)
            VALUES(#{id}, #{operations.scheduledAt}, #{operations.series}, #{operations.seriesOrder})
            """)
    void insertOperations(@Param("id") Long id, @Param("operations") ArticleOperations operations);

    @Delete("DELETE FROM blog_article_operations WHERE article_id = #{id}")
    void deleteOperations(Long id);

    @Select("""
            SELECT o.article_id FROM blog_article_operations o JOIN blog_article a ON a.id = o.article_id
            WHERE a.status = 'DRAFT' AND o.scheduled_at <= #{cutoff}
            ORDER BY o.scheduled_at, o.article_id LIMIT #{limit}
            """)
    List<Long> findDueIds(@Param("cutoff") String cutoff, @Param("limit") int limit);

    @Update("UPDATE blog_article_operations SET scheduled_at = NULL WHERE article_id = #{id} AND scheduled_at <= #{cutoff}")
    int clearDueSchedule(@Param("id") Long id, @Param("cutoff") String cutoff);

    @Update("UPDATE blog_article_operations SET scheduled_at = NULL WHERE article_id = #{id} AND scheduled_at IS NOT NULL")
    void clearSchedule(Long id);
}
