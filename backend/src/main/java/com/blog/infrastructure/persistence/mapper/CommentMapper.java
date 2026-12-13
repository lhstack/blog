package com.blog.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.blog.infrastructure.persistence.po.CommentPo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface CommentMapper extends BaseMapper<CommentPo> {
    @Select({
            "<script>",
            "SELECT article_id AS articleId, COUNT(*) AS total FROM blog_comment",
            "WHERE status = 'APPROVED' AND article_id IN",
            "<foreach collection='articleIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "GROUP BY article_id",
            "</script>"
    })
    List<CommentCount> countApprovedByArticleIds(@Param("articleIds") Collection<Long> articleIds);

    record CommentCount(Long articleId, Long total) {}
}
