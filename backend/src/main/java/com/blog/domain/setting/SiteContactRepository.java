package com.blog.domain.setting;

public interface SiteContactRepository {
    Contact findContact();

    void saveContact(Contact contact);

    record Contact(String github, String email) {}
}
