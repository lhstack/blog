package com.blog.application.setting;

import com.blog.domain.common.DomainException;
import com.blog.domain.setting.SiteContactRepository;
import com.blog.domain.setting.SiteContactRepository.Contact;
import com.blog.domain.setting.SiteIdentityRepository;
import com.blog.domain.setting.SiteIdentityRepository.Identity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;

@Service
public class SiteIdentityApplicationService {
    public static final int NAME_LIMIT = 40;
    public static final int TITLE_LIMIT = 80;
    public static final int DESCRIPTION_LIMIT = 500;

    private static final Contact EMPTY_CONTACT = new Contact("", "");

    private final SiteIdentityRepository repository;
    private final SiteContactRepository contacts;
    private final Identity defaults;

    public SiteIdentityApplicationService(SiteIdentityRepository repository,
                                          SiteContactRepository contacts,
                                          @Value("${blog.site.name}") String name,
                                          @Value("${blog.site.title}") String title,
                                          @Value("${blog.site.description}") String description) {
        this.repository = repository;
        this.contacts = contacts;
        this.defaults = new Identity(name, title, description);
    }

    @Transactional(readOnly = true)
    public IdentityView current() {
        Identity saved = repository.find();
        return view(saved == null ? defaults : saved, currentContact());
    }

    @Transactional
    public IdentityView update(String name, String title, String description, String github, String email) {
        var identity = new Identity(value(name, defaults.name(), NAME_LIMIT, "站点名称"),
                value(title, defaults.title(), TITLE_LIMIT, "个人身份"),
                value(description, defaults.description(), DESCRIPTION_LIMIT, "站点简介"));
        Contact old = currentContact();
        // Older callers can omit these optional fields; an explicit empty string clears the link.
        Contact contact = new Contact(github == null ? old.github() : githubUrl(github),
                email == null ? old.email() : email);
        repository.save(identity);
        if (github != null || email != null) contacts.saveContact(contact);
        return view(identity, contact);
    }

    private Contact currentContact() {
        Contact saved = contacts.findContact();
        return saved == null ? EMPTY_CONTACT : saved;
    }

    private static IdentityView view(Identity identity, Contact contact) {
        return new IdentityView(identity.name(), identity.title(), identity.description(), contact.github(), contact.email());
    }

    private static String githubUrl(String input) {
        String value = value(input, "", 2048, "GitHub 地址");
        if (value.isEmpty()) return "";
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException ex) {
            throw invalidGithub();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())
                || uri.getRawUserInfo() != null || uri.getPort() != -1
                || uri.getPath().isBlank() || "/".equals(uri.normalize().getPath())) {
            throw invalidGithub();
        }
        return value;
    }

    private static DomainException invalidGithub() {
        return DomainException.invalid("请输入 GitHub 个人主页、组织或仓库的 HTTPS 地址");
    }

    private static String value(String input, String fallback, int limit, String label) {
        String value = input == null ? "" : input.strip();
        if (value.length() > limit) throw DomainException.invalid(label + "最多 " + limit + " 字");
        return value.isEmpty() ? fallback : value;
    }

    public record IdentityView(String name, String title, String description, String github, String email) {}
}
