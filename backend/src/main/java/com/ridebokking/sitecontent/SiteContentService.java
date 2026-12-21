package com.ridebokking.sitecontent;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.i18n.I18nService;
import com.ridebokking.i18n.Language;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Website texts that Super Admin changes in Admin > Website content. Only changed texts are stored; the website
 * shows its built-in default for every other text. English ("en") is the fallback for other languages.
 * Every change needs a reason and is written to the audit log with the old and new text.
 * The public answer is cached in memory per language and cleared on every change.
 */
@Service
public class SiteContentService {

    public static final String EN = "en";
    static final int MAX_BODY = 30_000;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final SiteContentRepository repo;
    private final AuditService audit;
    private final I18nService i18n;
    private final Map<String, Map<String, Object>> cache = new ConcurrentHashMap<>();

    public SiteContentService(SiteContentRepository repo, AuditService audit, I18nService i18n) {
        this.repo = repo;
        this.audit = audit;
        this.i18n = i18n;
    }

    /** {lang, items: {key: {body, updatedAt}}}: texts changed for this language, else the English change. */
    public Map<String, Object> publicContent(String requested) {
        String lang = knownLanguage(requested) ? normalize(requested) : EN;
        return cache.computeIfAbsent(lang, l -> {
            Map<String, Object> items = new LinkedHashMap<>();
            List<SiteContent> rows = repo.findByLangInOrderByKeyAsc(EN.equals(l) ? List.of(EN) : List.of(EN, l));
            rows.stream().filter(r -> EN.equals(r.getLang())).forEach(r -> items.put(r.getKey(), view(r)));
            rows.stream().filter(r -> !EN.equals(r.getLang())).forEach(r -> items.put(r.getKey(), view(r)));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("lang", l);
            m.put("items", items);
            return m;
        });
    }

    /** For the Admin editor: the changed texts of this language and of English (the fallback). */
    public Map<String, Object> adminContent(String requested) {
        String lang = requireLanguage(requested);
        Map<String, Object> items = new LinkedHashMap<>();
        Map<String, Object> english = new LinkedHashMap<>();
        for (SiteContent r : repo.findByLangInOrderByKeyAsc(EN.equals(lang) ? List.of(EN) : List.of(EN, lang))) {
            Map<String, Object> v = view(r);
            v.put("updatedBy", r.getUpdatedBy());
            if (lang.equals(r.getLang())) items.put(r.getKey(), v);
            if (EN.equals(r.getLang())) english.put(r.getKey(), v);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lang", lang);
        m.put("items", items);
        m.put("english", english);
        m.put("languages", i18n.allLanguages().stream()
                .map((Language l) -> Map.of("code", l.getCode(), "name", l.getName(), "enabled", l.isEnabled())).toList());
        return m;
    }

    @Transactional
    public Map<String, Object> save(String key, String requestedLang, String body, Long actorId, String reason) {
        requireReason(reason);
        validateKey(key);
        String lang = requireLanguage(requestedLang);
        String text = body == null ? "" : body.replace("\r\n", "\n").strip();
        if (text.isEmpty()) throw ApiException.badRequest("VALUE_REQUIRED", "Text is empty. Use \"Back to default\" to show the built-in text.");
        if (text.length() > MAX_BODY) throw ApiException.badRequest("TEXT_TOO_LONG", "Text is too long (max " + MAX_BODY + " letters)");
        if ("faq.topics".equals(key)) validateFaq(text);
        SiteContent row = repo.findByKeyAndLang(key, lang).orElseGet(() -> {
            SiteContent n = new SiteContent();
            n.setKey(key);
            n.setLang(lang);
            return n;
        });
        String old = row.getBody();
        row.setBody(text);
        row.setUpdatedBy(actorId);
        row.setUpdatedAt(Instant.now());
        repo.save(row);
        audit.record(actorId, "SITE_CONTENT_UPDATED", "SITE_CONTENT", key + "@" + lang, old, text, reason.trim());
        cache.clear();
        Map<String, Object> v = view(row);
        v.put("key", key);
        v.put("lang", lang);
        return v;
    }

    /** Removes the change, so the website shows the built-in text again (or English, for another language). */
    @Transactional
    public Map<String, Object> reset(String key, String requestedLang, Long actorId, String reason) {
        requireReason(reason);
        validateKey(key);
        String lang = requireLanguage(requestedLang);
        SiteContent row = repo.findByKeyAndLang(key, lang).orElseThrow(() -> ApiException.notFound("Changed text " + key));
        repo.delete(row);
        audit.record(actorId, "SITE_CONTENT_RESET", "SITE_CONTENT", key + "@" + lang, row.getBody(), null, reason.trim());
        cache.clear();
        return Map.of("key", key, "lang", lang, "reset", true);
    }

    public void clearCache() { cache.clear(); }

    // ------------------------------------------------------------------ checks

    private static Map<String, Object> view(SiteContent r) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("body", r.getBody());
        v.put("updatedAt", r.getUpdatedAt() == null ? null : r.getUpdatedAt().toString());
        return v;
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
    }

    /** Website text keys: home.*, footer.*, page.<page>.* and faq.* (lower case, dots). */
    static void validateKey(String key) {
        if (key == null || key.length() > 80 || !key.matches("(home|footer|page|faq)(\\.[a-z0-9_]{1,40}){1,3}")) {
            throw ApiException.badRequest("INVALID_KEY", "Unknown website text");
        }
    }

    private static String normalize(String lang) {
        return lang == null ? EN : lang.trim().toLowerCase(Locale.ROOT);
    }

    private boolean knownLanguage(String lang) {
        String l = normalize(lang);
        return EN.equals(l) || i18n.allLanguages().stream().anyMatch(x -> x.getCode().equalsIgnoreCase(l));
    }

    private String requireLanguage(String lang) {
        if (lang == null || lang.isBlank()) return EN;
        if (!knownLanguage(lang)) throw ApiException.badRequest("UNKNOWN_LANGUAGE", "Add the language in Admin > Languages first");
        return normalize(lang);
    }

    /** [{key, title, items: [{q, a}]}]: the shape the website reads. */
    static void validateFaq(String text) {
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (RuntimeException e) {
            throw ApiException.badRequest("INVALID_FAQ", "FAQ is not in the right format");
        }
        if (root == null || !root.isArray() || root.size() > 30) throw ApiException.badRequest("INVALID_FAQ", "FAQ must be a list of up to 30 topics");
        for (JsonNode t : root) {
            if (!t.isObject() || !t.path("key").isString() || !t.path("key").asString().matches("[a-z0-9_-]{1,30}")
                    || !t.path("title").isString() || t.path("title").asString().isBlank() || t.path("title").asString().length() > 80
                    || !t.path("items").isArray() || t.path("items").size() > 60) {
                throw ApiException.badRequest("INVALID_FAQ", "Each FAQ topic needs a code (a-z), a title (max 80) and up to 60 questions");
            }
            for (JsonNode q : t.path("items")) {
                if (!q.isObject() || !q.path("q").isString() || q.path("q").asString().isBlank() || q.path("q").asString().length() > 300
                        || !q.path("a").isString() || q.path("a").asString().isBlank() || q.path("a").asString().length() > 3000) {
                    throw ApiException.badRequest("INVALID_FAQ", "Each question needs a question (max 300) and an answer (max 3000)");
                }
            }
        }
    }
}
