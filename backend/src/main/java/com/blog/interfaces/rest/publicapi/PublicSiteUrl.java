package com.blog.interfaces.rest.publicapi;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;

/** Generate public links from deployment configuration, never from request headers. */
@Component
class PublicSiteUrl {
    private final URI root;

    PublicSiteUrl(@Value("${blog.site.url}") String configuredUrl) {
        URI uri = URI.create(configuredUrl);
        if (!isWebUrl(uri) || uri.getPort() > 65535 || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))) {
            throw new IllegalArgumentException("blog.site.url 必须是站点的绝对 HTTP(S) 根地址");
        }
        this.root = uri.resolve("/");
    }

    String resolve(String path) {
        return root.resolve(path).toASCIIString();
    }

    String image(String source) {
        if (source == null || source.isBlank()) return null;
        try {
            URI uri = URI.create(source.strip());
            if (!uri.isAbsolute()) {
                if (!source.startsWith("/") || source.startsWith("//")) return null;
                uri = root.resolve(uri);
            }
            return isWebUrl(uri) ? uri.toASCIIString() : null;
        } catch (IllegalArgumentException ex) {
            return null; // Invalid optional cover URLs have no share image.
        }
    }

    private static boolean isWebUrl(URI uri) {
        return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null && uri.getRawUserInfo() == null;
    }
}
