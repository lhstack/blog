package com.blog.infrastructure.persistence.mapper;

import com.blog.domain.setting.SiteContactRepository;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SiteContactMapper extends SiteContactRepository {
    @Override
    @Select("SELECT github, email FROM blog_site_contact WHERE id = 1")
    Contact findContact();

    @Override
    @Insert("""
            INSERT INTO blog_site_contact (id, github, email) VALUES (1, #{github}, #{email})
            ON CONFLICT(id) DO UPDATE SET github = excluded.github, email = excluded.email
            """)
    @Insert(value = """
            INSERT INTO blog_site_contact (id, github, email) VALUES (1, #{github}, #{email})
            ON DUPLICATE KEY UPDATE github = #{github}, email = #{email}
            """, databaseId = "mysql")
    void saveContact(Contact contact);
}
