package com.blog.interfaces.rest.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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
    void keywordRulesPersistAndCanBePausedAndResumed() throws Exception {
        String token = json.readTree(mvc.perform(post("/api/auth/login")
                .contentType("application/json").content("""
                        {"username":"contact-test","password":"contact-test-password"}
                        """))
                .andReturn().getResponse().getContentAsByteArray()).path("token").asText();

        mvc.perform(put("/api/admin/comments/keyword-rules").header("blog-token", token)
                        .contentType("application/json").content("""
                                {"keywords":["spam","scam"]}
                                """))
                .andExpect(status().isOk());
        mvc.perform(put("/api/admin/comments/keyword-rules/enabled").header("blog-token", token)
                        .contentType("application/json").content("{\"enabled\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/comments/keyword-rules/enabled").header("blog-token", token))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string("false"));
        mvc.perform(put("/api/admin/comments/keyword-rules").header("blog-token", token)
                        .contentType("application/json").content("""
                                {"keywords":["updated"]}
                                """))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/comments/keyword-rules/enabled").header("blog-token", token))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string("false"));
        mvc.perform(post("/api/admin/comments/keyword-rules/enable").header("blog-token", token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/comments/keyword-rules").header("blog-token", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value("updated"));
    }

    @Test
    void submittedCommentsCanBeModeratedAndOnlyApprovedCommentsArePaginated() throws Exception {
        String token = json.readTree(mvc.perform(post("/api/auth/login")
                .contentType("application/json").content("""
                        {"username":"contact-test","password":"contact-test-password"}
                        """))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray())
                .path("token").asText();
        long articleId = json.readTree(mvc.perform(post("/api/admin/articles").header("blog-token", token)
                        .contentType("application/json").content("""
                                {"title":"Comment pagination","content":"Published article"}
                                """))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).path("id").asLong();
        mvc.perform(post("/api/admin/articles/{id}/publish", articleId).header("blog-token", token))
                .andExpect(status().isOk());

        String comments = "/api/public/articles/{id}/comments";
        long first = submitComment(comments, articleId, "First comment");
        long second = submitComment(comments, articleId, "Second comment");
        submitComment(comments, articleId, "Pending comment");
        for (long id : new long[]{first, second}) {
            mvc.perform(post("/api/admin/comments/{id}/moderate", id).header("blog-token", token)
                            .param("action", "approve"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get(comments, articleId).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").value("Second comment"));
        mvc.perform(get(comments, articleId).param("page", "2").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").value("First comment"));
    }

    private long submitComment(String path, long articleId, String content) throws Exception {
        var body = mvc.perform(post(path, articleId).contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("author", "Test reader", "content", content))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(body).path("data").path("id").asLong();
    }

    @Test
    void draftPreviewRequiresAnUnexpiredUnpredictableShareToken() throws Exception {
        String token = json.readTree(mvc.perform(post("/api/auth/login")
                .contentType("application/json").content("""
                        {"username":"contact-test","password":"contact-test-password"}
                        """))
                .andReturn().getResponse().getContentAsByteArray()).path("token").asText();
        String draft = mvc.perform(post("/api/admin/articles").header("blog-token", token)
                        .contentType("application/json").content("""
                                {"title":"Preview draft","content":"Draft body","tagIds":[]}
                                """))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long articleId = json.readTree(draft).path("id").asLong();
        String link = mvc.perform(post("/api/admin/articles/{id}/preview-link", articleId)
                        .header("blog-token", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String shareToken = json.readTree(link).path("token").asText();
        assertThat(shareToken).hasSize(43);
        mvc.perform(get("/api/public/articles/{id}", articleId)).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/preview/{token}", shareToken)).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Preview draft"));
        mvc.perform(get("/api/public/preview/{token}", "invalid-token")).andExpect(status().isNotFound());
    }

    @Test
    void backupRequiresConfirmationAndContainsAConsistentSqliteSnapshot() throws Exception {
        String token = json.readTree(mvc.perform(post("/api/auth/login")
                .contentType("application/json").content("""
                        {"username":"contact-test","password":"contact-test-password"}
                        """))
                .andReturn().getResponse().getContentAsByteArray()).path("token").asText();

        mvc.perform(post("/api/admin/backups").header("blog-token", token)
                        .param("confirm", "false"))
                .andExpect(status().isBadRequest());
        byte[] archive = mvc.perform(post("/api/admin/backups").header("blog-token", token)
                        .param("confirm", "true"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(archive.length).isPositive();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            var entry = zip.getNextEntry();
            assertThat(entry.getName()).isEqualTo("blog.db");
            assertThat(zip.readNBytes(16)).containsExactly(0x53, 0x51, 0x4c, 0x69, 0x74, 0x65, 0x20, 0x66,
                    0x6f, 0x72, 0x6d, 0x61, 0x74, 0x20, 0x33, 0x00);
        }
        var upload = new MockMultipartFile("file", "backup.zip", "application/zip", archive);
        mvc.perform(multipart("/api/admin/backups/restore").file(upload).header("blog-token", token)
                        .param("confirm", "false"))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/backups/restore").file(upload).header("blog-token", token)
                        .param("confirm", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_RESTART"));
    }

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
