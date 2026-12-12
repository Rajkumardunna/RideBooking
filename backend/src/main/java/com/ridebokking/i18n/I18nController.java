package com.ridebokking.i18n;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.i18n.I18nRepositories.TranslationRepository;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Public language bundles and Admin language management. */
@RestController
public class I18nController {

    private final I18nService service;
    private final TranslationRepository translations;
    private final JdbcTemplate jdbc;
    private final AdminScope scope;
    private final AuditService audit;

    public I18nController(I18nService service, TranslationRepository translations, JdbcTemplate jdbc, AdminScope scope, AuditService audit) {
        this.service = service;
        this.translations = translations;
        this.jdbc = jdbc;
        this.scope = scope;
        this.audit = audit;
    }

    // ---------- Public ----------

    @GetMapping("/api/public/languages")
    public Map<String, Object> languages() {
        return Map.of("defaultLanguage", service.defaultLanguage(), "languages", service.enabledLanguages());
    }

    @GetMapping("/api/public/i18n/{lang}")
    public Map<String, Object> bundle(@PathVariable String lang) {
        if (!service.isEnabled(lang)) throw ApiException.notFound("Language");
        return Map.of("language", lang, "fallback", I18nService.FALLBACK, "messages", service.bundle(lang));
    }

    // ---------- Admin ----------

    public record LanguageUpdate(Boolean enabled, Integer sortOrder, @NotBlank String reason) {}
    public record ReasonRequest(@NotBlank String reason) {}
    public record DraftRequest(@NotBlank String languageCode, @NotBlank @Size(max = 150) String key, @NotBlank @Size(max = 5000) String value) {}
    public record ImportRequest(Map<String, String> entries, @NotBlank String reason) {}
    public record CityLanguageRequest(@NotBlank String languageCode, @NotBlank String reason) {}

    @GetMapping("/api/admin/languages")
    public List<Language> adminLanguages() { return service.allLanguages(); }

    @PutMapping("/api/admin/languages/{code}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Language updateLanguage(@PathVariable String code, @Valid @RequestBody LanguageUpdate r) {
        return service.updateLanguage(code, r.enabled(), r.sortOrder(), CurrentUser.id(), r.reason());
    }

    @PostMapping("/api/admin/languages/{code}/default")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Language makeDefault(@PathVariable String code, @Valid @RequestBody ReasonRequest r) {
        return service.setDefault(code, CurrentUser.id(), r.reason());
    }

    /** City-wise default language. City Admin may change only their own cities. */
    @PutMapping("/api/admin/languages/city-default/{cityId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    @Transactional
    public Map<String, Object> cityDefault(@PathVariable Long cityId, @Valid @RequestBody CityLanguageRequest r) {
        scope.checkCity(cityId);
        if (!service.isEnabled(r.languageCode())) throw ApiException.badRequest("LANGUAGE_DISABLED", "Language is not enabled");
        List<String> old = jdbc.queryForList("select default_language from cities where id = ?", String.class, cityId);
        if (old.isEmpty()) throw ApiException.notFound("City");
        jdbc.update("update cities set default_language = ? where id = ?", r.languageCode(), cityId);
        audit.record(CurrentUser.id(), "CITY_LANGUAGE_CHANGED", "CITY", cityId, old.get(0), r.languageCode(), r.reason());
        return Map.of("cityId", cityId, "defaultLanguage", r.languageCode());
    }

    @GetMapping("/api/admin/translations")
    public Page<Translation> list(@RequestParam String lang, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        return translations.search(lang, q == null || q.isBlank() ? null : q.trim(), PageRequest.of(page, 100));
    }

    @PutMapping("/api/admin/translations")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Translation saveDraft(@Valid @RequestBody DraftRequest r) {
        return service.saveDraft(r.languageCode(), r.key(), r.value(), CurrentUser.id());
    }

    @DeleteMapping("/api/admin/translations/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Boolean> delete(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        service.delete(id, CurrentUser.id(), r.reason());
        return Map.of("ok", true);
    }

    @PostMapping("/api/admin/translations/{lang}/publish")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Integer> publish(@PathVariable String lang, @Valid @RequestBody ReasonRequest r) {
        return Map.of("published", service.publish(lang, CurrentUser.id(), r.reason()));
    }

    @GetMapping("/api/admin/translations/{lang}/export")
    public Map<String, String> export(@PathVariable String lang) { return service.export(lang); }

    @PostMapping("/api/admin/translations/{lang}/import")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Integer> importDrafts(@PathVariable String lang, @Valid @RequestBody ImportRequest r) {
        return Map.of("imported", service.importDrafts(lang, r.entries(), CurrentUser.id(), r.reason()));
    }
}
