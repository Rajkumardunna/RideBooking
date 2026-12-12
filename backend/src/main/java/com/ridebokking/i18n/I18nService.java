package com.ridebokking.i18n;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.i18n.I18nRepositories.LanguageRepository;
import com.ridebokking.i18n.I18nRepositories.TranslationRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Languages and translations.
 * Publish flow: edits are saved as drafts. Users see a text only after "Publish" for that language.
 * Missing texts fall back to English.
 */
@Service
public class I18nService {

    public static final String FALLBACK = "en";

    private final LanguageRepository languages;
    private final TranslationRepository translations;
    private final AuditService audit;

    public I18nService(LanguageRepository languages, TranslationRepository translations, AuditService audit) {
        this.languages = languages;
        this.translations = translations;
        this.audit = audit;
    }

    public List<Language> enabledLanguages() { return languages.findByEnabledTrueOrderBySortOrderAsc(); }

    public List<Language> allLanguages() { return languages.findAllByOrderBySortOrderAsc(); }

    public String defaultLanguage() {
        return languages.findFirstByIsDefaultTrue().map(Language::getCode).orElse(FALLBACK);
    }

    public boolean isEnabled(String code) {
        return code != null && languages.findById(code).map(Language::isEnabled).orElse(false);
    }

    /** Published texts for a language, English filling the gaps. */
    @Transactional(readOnly = true)
    public Map<String, String> bundle(String lang) {
        Map<String, String> out = new TreeMap<>();
        translations.findByLanguageCodeAndPublishedTrue(FALLBACK).forEach(t -> out.put(t.getMsgKey(), t.getValue()));
        if (!FALLBACK.equals(lang)) {
            translations.findByLanguageCodeAndPublishedTrue(lang).forEach(t -> out.put(t.getMsgKey(), t.getValue()));
        }
        return out;
    }

    /** One published text with English fallback; returns defaultText when nothing exists. */
    public String text(String lang, String key, String defaultText) {
        String l = lang == null ? FALLBACK : lang;
        return translations.findByLanguageCodeAndMsgKey(l, key).filter(Translation::isPublished).map(Translation::getValue)
                .or(() -> translations.findByLanguageCodeAndMsgKey(FALLBACK, key).filter(Translation::isPublished).map(Translation::getValue))
                .orElse(defaultText);
    }

    @Transactional
    public Language updateLanguage(String code, Boolean enabled, Integer sortOrder, Long actor, String reason) {
        requireReason(reason);
        Language l = languages.findById(code).orElseThrow(() -> ApiException.notFound("Language"));
        String old = "enabled=" + l.isEnabled() + " order=" + l.getSortOrder();
        if (enabled != null) {
            if (!enabled && l.isDefault()) throw ApiException.badRequest("DEFAULT_LANGUAGE", "The default language cannot be disabled");
            l.setEnabled(enabled);
        }
        if (sortOrder != null) l.setSortOrder(sortOrder);
        audit.record(actor, "LANGUAGE_UPDATED", "LANGUAGE", code, old, "enabled=" + l.isEnabled() + " order=" + l.getSortOrder(), reason);
        return languages.save(l);
    }

    @Transactional
    public Language setDefault(String code, Long actor, String reason) {
        requireReason(reason);
        Language l = languages.findById(code).orElseThrow(() -> ApiException.notFound("Language"));
        if (!l.isEnabled()) throw ApiException.badRequest("LANGUAGE_DISABLED", "Enable the language before making it the default");
        String old = defaultLanguage();
        for (Language x : languages.findAll()) {
            if (x.isDefault() && !x.getCode().equals(code)) { x.setDefault(false); languages.save(x); }
        }
        languages.flush();
        l.setDefault(true);
        audit.record(actor, "DEFAULT_LANGUAGE_CHANGED", "LANGUAGE", code, old, code, reason);
        return languages.save(l);
    }

    /** Saves a draft. New keys are created unpublished. */
    @Transactional
    public Translation saveDraft(String lang, String key, String value, Long actor) {
        if (!languages.existsById(lang)) throw ApiException.notFound("Language");
        if (key == null || !key.matches("[A-Za-z0-9_.\\-]{1,150}")) throw ApiException.badRequest("INVALID_KEY", "Key may use letters, numbers, dot, dash and underscore");
        Translation t = translations.findByLanguageCodeAndMsgKey(lang, key).orElseGet(() -> {
            Translation n = new Translation();
            n.setLanguageCode(lang);
            n.setMsgKey(key);
            n.setValue("");
            n.setPublished(false);
            return n;
        });
        t.setDraftValue(value);
        t.setUpdatedBy(actor);
        t.setUpdatedAt(Instant.now());
        return translations.save(t);
    }

    @Transactional
    public int importDrafts(String lang, Map<String, String> entries, Long actor, String reason) {
        requireReason(reason);
        if (entries == null || entries.isEmpty()) throw ApiException.badRequest("EMPTY_IMPORT", "Nothing to import");
        if (entries.size() > 5000) throw ApiException.badRequest("IMPORT_TOO_BIG", "Import at most 5000 texts at a time");
        entries.forEach((k, v) -> saveDraft(lang, k, v, actor));
        audit.record(actor, "TRANSLATIONS_IMPORTED", "LANGUAGE", lang, null, entries.size() + " drafts", reason);
        return entries.size();
    }

    /** Makes all drafts of a language visible to users. */
    @Transactional
    public int publish(String lang, Long actor, String reason) {
        requireReason(reason);
        List<Translation> drafts = translations.findByLanguageCodeAndDraftValueIsNotNull(lang);
        for (Translation t : drafts) {
            t.setValue(t.getDraftValue());
            t.setDraftValue(null);
            t.setPublished(true);
            t.setUpdatedBy(actor);
            t.setUpdatedAt(Instant.now());
        }
        translations.saveAll(drafts);
        audit.record(actor, "TRANSLATIONS_PUBLISHED", "LANGUAGE", lang, null, drafts.size() + " texts", reason);
        return drafts.size();
    }

    /** Export: the latest text for every key (draft if there is one). */
    public Map<String, String> export(String lang) {
        Map<String, String> out = new LinkedHashMap<>();
        translations.findByLanguageCodeOrderByMsgKeyAsc(lang)
                .forEach(t -> out.put(t.getMsgKey(), t.getDraftValue() != null ? t.getDraftValue() : t.getValue()));
        return out;
    }

    @Transactional
    public void delete(Long id, Long actor, String reason) {
        requireReason(reason);
        Translation t = translations.findById(id).orElseThrow(() -> ApiException.notFound("Translation"));
        translations.delete(t);
        audit.record(actor, "TRANSLATION_DELETED", "TRANSLATION", id, t.getLanguageCode() + ":" + t.getMsgKey() + "=" + t.getValue(), null, reason);
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
    }
}
