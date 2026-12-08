package com.blog.interfaces.rest.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"blog.admin.username=contact-test", "blog.admin.password=contact-test-password"})
@AutoConfigureMockMvc
class SiteContactIntegrationTest {
    private static final String IDENTITY = "/api/admin/settings/site/identity";
    private static final String PUBLIC_SITE = "/api/public/site";
    private static final String GITHUB = "https://github.com/example/blog";
    private static final String EMAIL = "hello+blog@example.com";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("blog.data-dir", dataDir::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void siteContactIsOptionalValidatedAndPersistedSeparatelyFromIdentity() throws Exception {
        String token = json.readTree(mvc.perform(post("/api/auth/login")
                .contentType("application/json").content("""
                        {"username":"contact-test","password":"contact-test-password"}
                        """))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray())
                .path("token").asText();

        saveIdentity(token, Map.of());
        mvc.perform(get(PUBLIC_SITE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.github").value("")).andExpect(jsonPath("$.email").value(""));
        mvc.perform(put(IDENTITY).contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());

        saveIdentity(token, Map.of("github", " " + GITHUB + " ", "email", " " + EMAIL + " "));
        assertThat(jdbc.queryForMap("SELECT github, email FROM blog_site_contact WHERE id = 1"))
                .containsEntry("github", GITHUB).containsEntry("email", EMAIL);
        mvc.perform(get(IDENTITY).header("blog-token", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.github").value(GITHUB)).andExpect(jsonPath("$.email").value(EMAIL));
        mvc.perform(get(PUBLIC_SITE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.github").value(GITHUB)).andExpect(jsonPath("$.email").value(EMAIL));

        for (Map<String, String> invalid : List.of(
                Map.of("github", "https://github.com/"), Map.of("github", "https://github.com@other.example/blog"),
                Map.of("github", "javascript:void(0)"), Map.of("email", "not-an-email"))) {
            mvc.perform(put(IDENTITY).header("blog-token", token).contentType("application/json")
                    .content(json.writeValueAsBytes(invalid))).andExpect(status().isBadRequest());
        }
        saveIdentity(token, Map.of()); // Older clients don't send contact fields.
        mvc.perform(get(PUBLIC_SITE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.github").value(GITHUB)).andExpect(jsonPath("$.email").value(EMAIL));

        saveIdentity(token, Map.of("github", ""));
        mvc.perform(get(PUBLIC_SITE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.github").value("")).andExpect(jsonPath("$.email").value(EMAIL));
        saveIdentity(token, Map.of("email", " "));
        mvc.perform(get(PUBLIC_SITE)).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Contact Test Blog"))
                .andExpect(jsonPath("$.github").value("")).andExpect(jsonPath("$.email").value(""));
    }

    private void saveIdentity(String token, Map<String, String> contact) throws Exception {
        var payload = new HashMap<>(contact);
        payload.put("name", "Contact Test Blog");
        payload.put("title", "Test subtitle");
        payload.put("description", "Test description");
        mvc.perform(put(IDENTITY).header("blog-token", token).contentType("application/json")
                .content(json.writeValueAsBytes(payload))).andExpect(status().isOk());
    }
}
