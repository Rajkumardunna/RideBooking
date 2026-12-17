package com.ridebokking.translate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Picks the translation service from the environment:
 * RB_TRANSLATE_PROVIDER = NONE (default) | GOOGLE | AZURE, RB_TRANSLATE_API_KEY, RB_TRANSLATE_AZURE_REGION (Azure only).
 * A missing key means no service (chat shows the original text), never a failed start-up.
 */
@Component
public class TranslationProviders {

    private static final Logger log = LoggerFactory.getLogger(TranslationProviders.class);

    private TranslationProvider active;

    public TranslationProviders(@Value("${rb.translate.provider:NONE}") String provider,
                                @Value("${rb.translate.api-key:}") String apiKey,
                                @Value("${rb.translate.azure-region:}") String region,
                                @Value("${rb.translate.base-url:}") String baseUrl) {
        String p = provider == null ? "NONE" : provider.trim().toUpperCase();
        if ("NONE".equals(p) || p.isEmpty()) {
            active = null;
        } else if (apiKey == null || apiKey.isBlank()) {
            log.warn("RB_TRANSLATE_PROVIDER={} but RB_TRANSLATE_API_KEY is empty: chat translation is off", p);
            active = null;
        } else if ("GOOGLE".equals(p)) {
            active = new HttpTranslationProviders.Google(apiKey.trim(), baseUrl);
        } else if ("AZURE".equals(p)) {
            active = new HttpTranslationProviders.Azure(apiKey.trim(), region, baseUrl);
        } else {
            log.warn("Unknown RB_TRANSLATE_PROVIDER {}: chat translation is off", p);
            active = null;
        }
        if (active != null) log.info("Chat translation: {}", active.name());
    }

    /** The configured service, or null when none is set up. */
    public TranslationProvider active() { return active; }

    /** Tests only. */
    public void replaceForTests(TranslationProvider p) { this.active = p; }
}
