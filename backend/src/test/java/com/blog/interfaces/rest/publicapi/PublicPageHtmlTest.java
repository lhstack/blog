package com.blog.interfaces.rest.publicapi;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PublicPageHtmlTest {
    @Test
    void articleMarkdownKeepsCenteredRelativeImage() {
        var body = Jsoup.parseBodyFragment(PublicPageHtml.articleMarkdown("""
                <p align="center"><img src="/media/overview-5205cb0efdb8413e.jpg" alt="概览页" width="100%" /></p>
                """)).body();

        var image = body.selectFirst("p[align=center] > img");
        assertThat(image).isNotNull();
        assertThat(image.attr("src")).isEqualTo("/media/overview-5205cb0efdb8413e.jpg");
        assertThat(image.attr("alt")).isEqualTo("概览页");
        assertThat(image.attr("width")).isEqualTo("100%");
    }

    @Test
    void articleMarkdownKeepsCodeAndDollarSignsLiteral() {
        String snippet = "<img src=\"example.png\" />";
        var body = Jsoup.parseBodyFragment(PublicPageHtml.articleMarkdown("""
                ```html
                %s
                ```

                $x + y$
                """.formatted(snippet))).body();

        assertThat(body.select("pre > code").text()).isEqualTo(snippet);
        assertThat(body.select("img")).isEmpty();
        assertThat(body.select("p").text()).isEqualTo("$x + y$");
    }
}
