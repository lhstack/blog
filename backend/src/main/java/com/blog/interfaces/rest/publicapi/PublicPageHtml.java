package com.blog.interfaces.rest.publicapi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Fills explicitly marked slots in the built Vue entry without altering its asset references. */
final class PublicPageHtml {
    private static final String HEAD_START = "<!-- blog:head:start -->";
    private static final String HEAD_END = "<!-- blog:head:end -->";
    private static final String BODY = "<!-- blog:body -->";
    private static final List<Extension> MARKDOWN_EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser MARKDOWN = Parser.builder().extensions(MARKDOWN_EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().extensions(MARKDOWN_EXTENSIONS)
            .escapeHtml(true).sanitizeUrls(true).softbreak("<br>\n").build();

    private final String beforeHead;
    private final String betweenHeadAndBody;
    private final String afterBody;
    private final ObjectMapper json;

    PublicPageHtml(String entry, ObjectMapper json) {
        int head = entry.indexOf(HEAD_START);
        int end = entry.indexOf(HEAD_END);
        int body = entry.indexOf(BODY);
        if (head < 0 || end < head + HEAD_START.length() || body < end + HEAD_END.length()) {
            throw new IllegalStateException("前端 index.html 缺少 SEO 插槽，请重新构建前端");
        }
        this.beforeHead = entry.substring(0, head);
        this.betweenHeadAndBody = entry.substring(end + HEAD_END.length(), body);
        this.afterBody = entry.substring(body + BODY.length());
        this.json = json;
    }

    String render(Metadata meta, String body) throws JsonProcessingException {
        String image = meta.image() == null ? "" : property("og:image", meta.image())
                + name("twitter:image", meta.image());
        String structuredData = meta.structuredData().isEmpty() ? ""
                : "<script type=\"application/ld+json\">" + safeJson(meta.structuredData()) + "</script>\n";
        String head = "<title>" + escape(meta.title()) + "</title>\n"
                + name("description", meta.description())
                + "<link rel=\"canonical\" href=\"" + escape(meta.canonical()) + "\">\n"
                + property("og:type", meta.type())
                + property("og:site_name", meta.siteName())
                + property("og:title", meta.title())
                + property("og:description", meta.description())
                + property("og:url", meta.canonical())
                + image
                + name("twitter:card", meta.image() == null ? "summary" : "summary_large_image")
                + name("twitter:title", meta.title())
                + name("twitter:description", meta.description())
                + structuredData;
        return beforeHead + head + betweenHeadAndBody + body + afterBody;
    }

    static String markdown(String value) {
        return value == null || value.isBlank() ? "" : RENDERER.render(MARKDOWN.parse(value));
    }

    static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value, StandardCharsets.UTF_8.name());
    }

    private String safeJson(Map<String, Object> value) throws JsonProcessingException {
        // JSON is embedded in a script element, not an HTML attribute. Escape '<' before insertion.
        return json.writeValueAsString(value).replace("<", "\\u003c");
    }

    private static String property(String key, String value) {
        return "<meta property=\"" + key + "\" content=\"" + escape(value) + "\">\n";
    }

    private static String name(String key, String value) {
        return "<meta name=\"" + key + "\" content=\"" + escape(value) + "\">\n";
    }

    record Metadata(String title, String description, String canonical, String siteName, String type,
                    String image, Map<String, Object> structuredData) {}
}
