package com.ridebokking.translate;

import java.util.List;

/**
 * An online machine-translation service. Chosen with RB_TRANSLATE_PROVIDER (NONE | GOOGLE | AZURE) and its key in
 * RB_TRANSLATE_API_KEY. A new service is added by implementing this and naming it in {@link TranslationProviders}.
 */
public interface TranslationProvider {
    String name();

    /** Translates every text into the target language (en, te, hi). Same size and order as texts. Throws on failure. */
    List<String> translate(List<String> texts, String target);
}
