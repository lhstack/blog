package com.blog.interfaces.rest.publicapi;

import com.blog.application.article.ArticleApplicationService;
import com.blog.application.article.ArticleViews.PublicPage;
import com.blog.application.setting.SiteIdentityApplicationService;
import com.blog.application.site.RssFeedApplicationService;
import com.blog.application.site.SiteApplicationService;
import com.blog.domain.common.DomainException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static com.blog.interfaces.rest.publicapi.PublicPageHtml.escape;

@Hidden
@RestController
@ConditionalOnResource(resources = "classpath:/static/index.html")
public class PublicPageController {
    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final String NAV = """
            <nav aria-label="站点导航"><a href="/">首页</a> · <a href="/articles">文章</a> ·
            <a href="/archives">归档</a> · <a href="/about">关于</a></nav>
            """;

    private final ArticleApplicationService articles;
    private final SiteIdentityApplicationService identity;
    private final SiteApplicationService site;
    private final RssFeedApplicationService recent;
    private final PublicSiteUrl urls;
    private final PublicPageHtml html;

    public PublicPageController(ArticleApplicationService articles, SiteIdentityApplicationService identity,
                                SiteApplicationService site, RssFeedApplicationService recent,
                                PublicSiteUrl urls, ObjectMapper json,
                                @Value("classpath:/static/index.html") Resource entry) throws IOException {
        this.articles = articles;
        this.identity = identity;
        this.site = site;
        this.recent = recent;
        this.urls = urls;
        this.html = new PublicPageHtml(entry.getContentAsString(StandardCharsets.UTF_8), json);
    }

    @GetMapping(value = {"/", "/articles", "/archives", "/about"}, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> publicPage(HttpServletRequest request) throws JsonProcessingException {
        String path = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        var info = identity.current();
        String heading = switch (path) {
            case "/articles" -> "文章";
            case "/archives" -> "归档";
            case "/about" -> "关于";
            default -> info.name();
        };
        String title = "/".equals(path) ? info.name() + " · " + info.title() : heading + " · " + info.name();
        String excerpt = "<p>" + escape(info.description()) + "</p>";
        String body = "/about".equals(path)
                ? "<div class=\"markdown-body\">" + PublicPageHtml.markdown(site.about().markdown()) + "</div>"
                : excerpt + recentLinks();
        var meta = new PublicPageHtml.Metadata(title, info.description(), urls.resolve(path), info.name(),
                "website", null, Map.of());
        return page(meta, "<h1>" + escape(heading) + "</h1>\n" + body);
    }

    @GetMapping(value = {"/articles/{id}", "/articles/{id}/"}, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> article(@PathVariable String id,
                                          @RequestParam(required = false) String preview) throws JsonProcessingException {
        if (!id.matches("[0-9]{1,19}")) return notFound();
        if (preview != null) return previewShell(preview);
        long articleId;
        try {
            articleId = Long.parseLong(id);
        } catch (NumberFormatException ex) {
            return notFound();
        }
        PublicPage article;
        try {
            article = articles.publishedPage(articleId);
        } catch (DomainException ex) {
            if ("NOT_FOUND".equals(ex.code())) return notFound();
            throw ex;
        }

        var info = identity.current();
        String canonical = urls.resolve("/articles/" + article.id());
        String image = urls.image(article.cover());
        String description = article.summary() == null || article.summary().isBlank()
                ? info.description() : article.summary();
        var meta = new PublicPageHtml.Metadata(article.title() + " · " + info.name(), description, canonical,
                info.name(), "article", image, articleSchema(article, canonical, image, description, info.name()));
        String cover = image == null ? "" : "<img src=\"" + escape(image) + "\" alt=\"" + escape(article.title()) + "\">\n";
        return page(meta, "<article><h1>" + escape(article.title()) + "</h1>\n" + cover
                + "<div class=\"markdown-body\">" + PublicPageHtml.articleMarkdown(article.content()) + "</div></article>");
    }

    private ResponseEntity<String> previewShell(String token) throws JsonProcessingException {
        if (!token.matches("[A-Za-z0-9_-]{43}")) return notFound();
        // 只返回 SPA 外壳；草稿内容须经预览 API 校验令牌后读取。
        var meta = new PublicPageHtml.Metadata("文章预览", "", null, "", "website", null, Map.of());
        return ResponseEntity.ok().contentType(HTML).cacheControl(CacheControl.noStore())
                .header("X-Robots-Tag", "noindex, nofollow")
                .header("Referrer-Policy", "no-referrer")
                .body(html.render(meta, ""));
    }

    private ResponseEntity<String> page(PublicPageHtml.Metadata meta, String content) throws JsonProcessingException {
        String body = "<main class=\"blog-initial\">" + NAV + content + "</main>";
        return ResponseEntity.ok().contentType(HTML).cacheControl(CacheControl.noStore()).body(html.render(meta, body));
    }

    private static ResponseEntity<String> notFound() {
        return ResponseEntity.status(404).contentType(HTML).cacheControl(CacheControl.noStore()).body("""
                <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
                <meta name="robots" content="noindex"><title>文章未找到</title></head>
                <body><main><h1>文章未找到</h1><a href="/articles">返回文章列表</a></main></body></html>
                """);
    }

    private String recentLinks() {
        var entries = recent.latest().entries();
        if (entries.isEmpty()) return "";
        String items = entries.stream().map(entry -> "<li><a href=\"/articles/" + entry.id() + "\">"
                + escape(entry.title()) + "</a></li>").collect(Collectors.joining("\n"));
        return "<h2>近期文章</h2><ul>\n" + items + "\n</ul>";
    }

    private static Map<String, Object> articleSchema(PublicPage article, String canonical, String image,
                                                     String description, String siteName) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("@context", "https://schema.org");
        schema.put("@type", "BlogPosting");
        schema.put("headline", article.title());
        schema.put("description", description);
        schema.put("mainEntityOfPage", canonical);
        schema.put("publisher", Map.of("@type", "Organization", "name", siteName));
        if (image != null) schema.put("image", image);
        var zone = ZoneId.systemDefault();
        if (article.publishedAt() != null) {
            schema.put("datePublished", article.publishedAt().atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
        if (article.updatedAt() != null) {
            schema.put("dateModified", article.updatedAt().atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
        return schema;
    }
}
