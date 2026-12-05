package com.blog.interfaces.rest.publicapi;

import com.blog.application.article.ArticleApplicationService;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static com.blog.interfaces.rest.publicapi.PublicPageHtml.escape;

@Hidden
@RestController
public class PublicDiscoveryController {
    private static final List<String> PUBLIC_PAGES = List.of("/", "/articles", "/archives", "/about");
    // The sitemap protocol allows at most 50,000 URLs per file.
    private static final int ARTICLE_LIMIT = 50_000 - PUBLIC_PAGES.size();
    private static final CacheControl DISCOVERY_CACHE = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();

    private final ArticleApplicationService articles;
    private final PublicSiteUrl urls;

    public PublicDiscoveryController(ArticleApplicationService articles, PublicSiteUrl urls) {
        this.articles = articles;
        this.urls = urls;
    }

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> robots() {
        return ResponseEntity.ok().contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .cacheControl(DISCOVERY_CACHE).body("""
                        User-agent: *
                        Disallow: /admin
                        Disallow: /api/admin
                        Disallow: /api/auth
                        Sitemap: %s
                        """.formatted(urls.resolve("/sitemap.xml")));
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
                """);
        PUBLIC_PAGES.forEach(path -> appendUrl(xml, path, null));
        articles.publishedSitemap(ARTICLE_LIMIT)
                .forEach(article -> appendUrl(xml, "/articles/" + article.id(), article.updatedAt()));
        return ResponseEntity.ok().contentType(new MediaType("application", "xml", StandardCharsets.UTF_8))
                .cacheControl(DISCOVERY_CACHE).body(xml.append("</urlset>\n").toString());
    }

    private void appendUrl(StringBuilder xml, String path, LocalDateTime modifiedAt) {
        xml.append("  <url><loc>").append(escape(urls.resolve(path))).append("</loc>");
        if (modifiedAt != null) xml.append("<lastmod>").append(modifiedAt.toLocalDate()).append("</lastmod>");
        xml.append("</url>\n");
    }
}
