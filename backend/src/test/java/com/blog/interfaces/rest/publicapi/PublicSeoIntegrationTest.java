package com.blog.interfaces.rest.publicapi;

import com.blog.application.article.ArticleApplicationService;
import com.blog.application.article.ArticleCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "blog.site.url=https://blog.example.test")
@AutoConfigureMockMvc
class PublicSeoIntegrationTest {
    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("blog.data-dir", dataDir::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired ArticleApplicationService articles;

    @Test
    void publicPagesAndDiscoveryUsePublishedContentWithoutAddingViews() throws Exception {
        var article = articles.create(new ArticleCommand("开发 & 写作", "首屏 \"摘要\"", """
                ## 不运行 JavaScript 也能读到这行

                **正文**与 <b>原样显示的 HTML</b>
                """, "/media/cover.png", null, List.of(), false));
        var draft = articles.create(new ArticleCommand("未发布标题", "草稿摘要", "私有正文", null, null, List.of(), false));
        articles.publish(article.id(), false);
        String path = "/articles/" + article.id();
        String canonical = "https://blog.example.test" + path;

        var response = mvc.perform(get(path).param("ref", "example"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).contains("<title>开发 &amp; 写作 ·", "首屏 &quot;摘要&quot;", canonical,
                "property=\"og:image\" content=\"https://blog.example.test/media/cover.png\"",
                "\"@type\":\"BlogPosting\"", "<h1>开发 &amp; 写作</h1>",
                "<h2>不运行 JavaScript 也能读到这行</h2>", "<strong>正文</strong>",
                "&lt;b&gt;原样显示的 HTML&lt;/b&gt;", "/assets/seo-fixture.js")
                .doesNotContain("<b>原样显示的 HTML</b>", "ref=example");
        assertThat(articles.adminDetail(article.id()).viewCount()).isZero();
        mvc.perform(get("/api/public" + path)).andExpect(status().isOk()).andExpect(jsonPath("$.viewCount").value(1));

        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"" + path + "\"")));
        mvc.perform(get("/archives")).andExpect(status().isOk())
                .andExpect(content().string(containsString("rel=\"canonical\" href=\"https://blog.example.test/archives\"")));

        for (String id : List.of(draft.id().toString(), Long.toString(Long.MAX_VALUE), "not-an-id")) {
            mvc.perform(get("/articles/" + id)).andExpect(status().isNotFound())
                    .andExpect(content().string(containsString("content=\"noindex\"")));
        }

        mvc.perform(get("/robots.txt")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Sitemap: https://blog.example.test/sitemap.xml")));
        var sitemap = mvc.perform(get("/sitemap.xml")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/xml"))
                .andReturn().getResponse().getContentAsString();
        assertThat(sitemap).contains("<loc>" + canonical + "</loc>", "<lastmod>")
                .doesNotContain("/articles/" + draft.id() + "</loc>", "/admin");
        mvc.perform(get("/rss.xml")).andExpect(status().isOk())
                .andExpect(content().string(containsString("<link>" + canonical + "</link>")));

        articles.withdraw(article.id());
        mvc.perform(get(path)).andExpect(status().isNotFound());
        assertThat(mvc.perform(get("/sitemap.xml")).andReturn().getResponse().getContentAsString())
                .doesNotContain(canonical);
    }
}
