package com.ridebokking.i18n;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class I18nIT extends IntegrationTestBase {

    @Test
    void publicLanguagesAndBundles() throws Exception {
        get("/api/public/languages", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultLanguage").value("en"))
                .andExpect(jsonPath("$.languages[?(@.code == 'te')]").exists())
                .andExpect(jsonPath("$.languages[?(@.code == 'hi')]").exists())
                .andExpect(jsonPath("$.languages[?(@.code == 'ta')]").doesNotExist());
        get("/api/public/i18n/te", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages['chatbot.title']").value("సహాయకుడు"))
                .andExpect(jsonPath("$.messages['error.SEAT_NOT_AVAILABLE']").exists());
        get("/api/public/i18n/hi", null).andExpect(jsonPath("$.messages['common.ok']").value("ठीक है"));
        get("/api/public/i18n/ta", null).andExpect(status().isNotFound()); // not enabled yet
    }

    @Test
    void draftsAreHiddenUntilPublishedAndEnglishFillsGaps() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/translations", admin, Map.of("languageCode", "en", "key", "it.only_en", "value", "Hello tester"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(false));
        get("/api/public/i18n/te", null).andExpect(jsonPath("$.messages['it.only_en']").doesNotExist());
        postJson("/api/admin/translations/en/publish", admin, Map.of("reason", "IT publish"))
                .andExpect(jsonPath("$.published").value(1));
        // Telugu has no such key -> English fallback
        get("/api/public/i18n/te", null).andExpect(jsonPath("$.messages['it.only_en']").value("Hello tester"));

        // Editing a published Telugu text: users keep the old text until publish
        putJson("/api/admin/translations", admin, Map.of("languageCode", "te", "key", "common.retry", "value", "మళ్ళీ చేయండి"))
                .andExpect(status().isOk());
        get("/api/public/i18n/te", null).andExpect(jsonPath("$.messages['common.retry']").value("మళ్ళీ ప్రయత్నించండి"));
        get("/api/admin/translations/te/export", admin).andExpect(jsonPath("$['common.retry']").value("మళ్ళీ చేయండి"));
        postJson("/api/admin/translations/te/publish", admin, Map.of("reason", "Shorter text")).andExpect(status().isOk());
        get("/api/public/i18n/te", null).andExpect(jsonPath("$.messages['common.retry']").value("మళ్ళీ చేయండి"));

        postJson("/api/admin/translations/hi/import", admin, Map.of("entries", Map.of("it.import_a", "क", "it.import_b", "ख"), "reason", "bulk"))
                .andExpect(jsonPath("$.imported").value(2));
        get("/api/public/i18n/hi", null).andExpect(jsonPath("$.messages['it.import_a']").doesNotExist());
        get("/api/admin/audit-logs?entityType=LANGUAGE&entityId=te", admin)
                .andExpect(jsonPath("$.content[0].action").value("TRANSLATIONS_PUBLISHED"));
    }

    @Test
    void onlySuperAdminManagesLanguagesAndCityAdminOnlyOwnCity() throws Exception {
        String support = login(TestAccounts.SUPPORT_ADMIN);
        putJson("/api/admin/translations", support, Map.of("languageCode", "en", "key", "x.y", "value", "z")).andExpect(status().isForbidden());

        String admin = login(TestAccounts.SUPER_ADMIN);
        postJson("/api/admin/languages/ta/default", admin, Map.of("reason", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LANGUAGE_DISABLED"));
        putJson("/api/admin/languages/en", admin, Map.of("enabled", false, "reason", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DEFAULT_LANGUAGE"));
        putJson("/api/admin/languages/kn", admin, Map.of("enabled", true, "reason", "Karnataka launch"))
                .andExpect(jsonPath("$.enabled").value(true));
        get("/api/public/languages", null).andExpect(jsonPath("$.languages[?(@.code == 'kn')]").exists());
        putJson("/api/admin/languages/kn", admin, Map.of("enabled", false, "reason", "not ready")).andExpect(status().isOk());

        List<Map<String, Object>> cities = read(get("/api/admin/cities", admin), "$");
        Number hyd = (Number) cities.stream().filter(c -> "HYD".equals(c.get("code"))).findFirst().orElseThrow().get("id");
        Number vja = (Number) cities.stream().filter(c -> "VJA".equals(c.get("code"))).findFirst().orElseThrow().get("id");
        String cityAdmin = login(TestAccounts.CITY_ADMIN_HYD);
        putJson("/api/admin/languages/city-default/" + vja, cityAdmin, Map.of("languageCode", "hi", "reason", "x")).andExpect(status().isForbidden());
        putJson("/api/admin/languages/city-default/" + hyd, cityAdmin, Map.of("languageCode", "hi", "reason", "Many Hindi users"))
                .andExpect(status().isOk());
        putJson("/api/admin/languages/city-default/" + hyd, cityAdmin, Map.of("languageCode", "te", "reason", "restore"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.defaultLanguage").value("te"));
    }
}
