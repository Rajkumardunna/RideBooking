package com.ridebokking.sitecontent;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.audit.AuditLogRepository;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Admin > Website content: Super Admin edits website texts with a reason; the public API serves them. */
class SiteContentIT extends IntegrationTestBase {

    @Autowired SiteContentRepository repo;
    @Autowired SiteContentService service;
    @Autowired AuditLogRepository auditLogs;

    @AfterEach
    void clean() {
        repo.deleteAll();
        service.clearCache();
    }

    @Test
    void superAdminChangesTextPublicSeesItAndCanGoBackToDefault() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        get("/api/public/site-content", null).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", Matchers.containsString("max-age=60")))
                .andExpect(jsonPath("$.lang").value("en"))
                .andExpect(jsonPath("$.items['home.hero.title']").doesNotExist());

        putJson("/api/admin/site-content/home.hero.title", sa, Map.of("body", "  Where to, friend?  ", "reason", "New hero"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.body").value("Where to, friend?"));
        get("/api/public/site-content?lang=en", null)
                .andExpect(jsonPath("$.items['home.hero.title'].body").value("Where to, friend?"))
                .andExpect(jsonPath("$.items['home.hero.title'].updatedAt").isNotEmpty());
        // Second save updates the same row; audit keeps old and new text with the reason.
        putJson("/api/admin/site-content/home.hero.title", sa, Map.of("body", "Where to?", "reason", "Shorter"))
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(1, repo.count());
        var last = auditLogs.findAll().stream().filter(a -> "SITE_CONTENT_UPDATED".equals(a.getAction()))
                .reduce((a, b) -> b).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals("Where to, friend?", last.getOldValue());
        org.junit.jupiter.api.Assertions.assertEquals("Where to?", last.getNewValue());
        org.junit.jupiter.api.Assertions.assertEquals("Shorter", last.getReason());
        org.junit.jupiter.api.Assertions.assertEquals("home.hero.title@en", last.getEntityId());

        postJson("/api/admin/site-content/home.hero.title/reset", sa, Map.of("reason", "Back to built-in"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reset").value(true));
        get("/api/public/site-content", null).andExpect(jsonPath("$.items['home.hero.title']").doesNotExist());
        postJson("/api/admin/site-content/home.hero.title/reset", sa, Map.of("reason", "again")).andExpect(status().isNotFound());
    }

    @Test
    void otherLanguageFallsBackToEnglishChange() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/site-content/footer.blurb?lang=en", sa, Map.of("body", "English blurb", "reason", "r")).andExpect(status().isOk());
        putJson("/api/admin/site-content/page.about.title?lang=te", sa, Map.of("body", "మా గురించి", "reason", "Telugu")).andExpect(status().isOk());
        get("/api/public/site-content?lang=te", null)
                .andExpect(jsonPath("$.lang").value("te"))
                .andExpect(jsonPath("$.items['page.about.title'].body").value("మా గురించి"))
                .andExpect(jsonPath("$.items['footer.blurb'].body").value("English blurb"));
        get("/api/public/site-content?lang=en", null).andExpect(jsonPath("$.items['page.about.title']").doesNotExist());
        // Unknown language: public gets English, Admin is told to add the language first.
        get("/api/public/site-content?lang=xx", null).andExpect(jsonPath("$.lang").value("en"));
        putJson("/api/admin/site-content/footer.blurb?lang=xx", sa, Map.of("body", "x", "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UNKNOWN_LANGUAGE"));
        get("/api/admin/site-content?lang=te", sa).andExpect(status().isOk())
                .andExpect(jsonPath("$.items['page.about.title'].body").value("మా గురించి"))
                .andExpect(jsonPath("$.english['footer.blurb'].body").value("English blurb"))
                .andExpect(jsonPath("$.languages[?(@.code=='te')]").isNotEmpty());
    }

    @Test
    void checksReasonKeyTextAndFaqShape() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/site-content/home.hero.title", sa, Map.of("body", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        putJson("/api/admin/site-content/system.secret", sa, Map.of("body", "x", "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_KEY"));
        putJson("/api/admin/site-content/home.hero.title", sa, Map.of("body", "   ", "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALUE_REQUIRED"));
        putJson("/api/admin/site-content/page.terms.body", sa, Map.of("body", "a".repeat(SiteContentService.MAX_BODY + 1), "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEXT_TOO_LONG"));
        putJson("/api/admin/site-content/faq.topics", sa, Map.of("body", "{\"not\":\"a list\"}", "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FAQ"));
        putJson("/api/admin/site-content/faq.topics", sa, Map.of("body", "[{\"key\":\"bus\",\"title\":\"Bus\",\"items\":[{\"q\":\"Q?\",\"a\":\"\"}]}]", "reason", "r"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FAQ"));
        putJson("/api/admin/site-content/faq.topics", sa, Map.of("body", "[{\"key\":\"bus\",\"title\":\"Bus\",\"items\":[{\"q\":\"Q?\",\"a\":\"A.\"}]}]", "reason", "r"))
                .andExpect(status().isOk());
    }

    @Test
    void onlySuperAdminCanEdit() throws Exception {
        for (String phone : new String[] {TestAccounts.CITY_ADMIN_HYD, TestAccounts.SUPPORT_ADMIN, TestAccounts.CUSTOMER_MALE}) {
            String t = login(phone);
            get("/api/admin/site-content", t).andExpect(status().isForbidden());
            putJson("/api/admin/site-content/home.hero.title", t, Map.of("body", "x", "reason", "r")).andExpect(status().isForbidden());
            call(post("/api/admin/site-content/home.hero.title/reset"), t, Map.of("reason", "r")).andExpect(status().isForbidden());
        }
        get("/api/admin/site-content", null).andExpect(status().isUnauthorized());
    }
}
