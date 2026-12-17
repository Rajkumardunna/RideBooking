package com.ridebokking.translate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Shows chat messages in the reader's language (en, te, hi).
 * <ol>
 * <li>Quick replies (the ready-made chips in the app) are matched exactly and shown in the reader's language from
 *     the built-in list: free, instant, no outside service.</li>
 * <li>A message already written in the reader's script (Telugu, Devanagari, or plain English letters for en) is left
 *     as it is, so the paid service is not asked for nothing.</li>
 * <li>Anything else goes to the configured translation service once per message and language (cached in
 *     ride_message_translations). If the service is not set up or fails, the original text is shown; after a failure
 *     the service is not asked again for {@link #BACKOFF_SECONDS} seconds.</li>
 * </ol>
 */
@Service
public class ChatTranslator {

    private static final Logger log = LoggerFactory.getLogger(ChatTranslator.class);
    public static final Set<String> LANGS = Set.of("en", "te", "hi");
    static final int BACKOFF_SECONDS = 60;

    /** Same texts as the app's quick-reply chips (assets/l10n chat_q_*), by sender role and key. */
    static final Map<String, Map<String, Map<String, String>>> QUICK = Map.of(
            "DRIVER", Map.of(
                    "coming", Map.of("en", "I am on the way", "te", "నేను వస్తున్నాను", "hi", "मैं आ रहा हूँ"),
                    "arrived", Map.of("en", "I have arrived at the pickup", "te", "నేను పికప్ దగ్గరికి వచ్చాను", "hi", "मैं पिकअप पर पहुँच गया हूँ"),
                    "where", Map.of("en", "Where are you exactly?", "te", "మీరు సరిగ్గా ఎక్కడ ఉన్నారు?", "hi", "आप ठीक कहाँ हैं?")),
            "CUSTOMER", Map.of(
                    "coming", Map.of("en", "I am coming", "te", "నేను వస్తున్నాను", "hi", "मैं आ रहा हूँ"),
                    "here", Map.of("en", "I am at the pickup point", "te", "నేను పికప్ పాయింట్ దగ్గర ఉన్నాను", "hi", "मैं पिकअप पॉइंट पर हूँ"),
                    "wait", Map.of("en", "Please wait 2 minutes", "te", "దయచేసి 2 నిమిషాలు ఆగండి", "hi", "कृपया 2 मिनट रुकें")));

    private final TranslationProviders providers;
    private final JdbcTemplate jdbc;
    private volatile Instant pausedUntil = Instant.EPOCH;

    public ChatTranslator(TranslationProviders providers, JdbcTemplate jdbc) {
        this.providers = providers;
        this.jdbc = jdbc;
    }

    public record Msg(Long id, String senderRole, String text) {}

    public static String lang(String preferred) {
        String l = preferred == null ? "en" : preferred.trim().toLowerCase();
        return LANGS.contains(l) ? l : "en";
    }

    /** The quick reply in the target language, or null when the text is not a quick reply. */
    static String quickReply(String senderRole, String text, String target) {
        Map<String, Map<String, String>> byKey = QUICK.get(senderRole);
        if (byKey == null || text == null) return null;
        String t = text.strip();
        for (Map<String, String> v : byKey.values()) {
            if (v.containsValue(t)) return v.get(target);
        }
        return null;
    }

    /** True when the text is clearly already in the target language's script. */
    static boolean alreadyIn(String text, String target) {
        int telugu = 0, deva = 0, latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x0C00 && c <= 0x0C7F) telugu++;
            else if (c >= 0x0900 && c <= 0x097F) deva++;
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
        }
        return switch (target) {
            case "te" -> telugu > 0 && deva == 0 && telugu >= latin;
            case "hi" -> deva > 0 && telugu == 0 && deva >= latin;
            // English reader: only Latin letters (Telugu or Hindi typed in English letters cannot be told apart cheaply)
            default -> telugu == 0 && deva == 0;
        };
    }

    public boolean serviceConfigured() { return providers.active() != null; }

    /**
     * Returns, for each message that needs it, the text to show to a reader of language target. Messages that stay as
     * they are have no entry.
     */
    public Map<Long, String> translate(List<Msg> msgs, String target) {
        Map<Long, String> out = new HashMap<>();
        List<Msg> needService = new ArrayList<>();
        for (Msg m : msgs) {
            String q = quickReply(m.senderRole(), m.text(), target);
            if (q != null) {
                if (!q.equals(m.text().strip())) out.put(m.id(), q);
            } else if (!alreadyIn(m.text(), target)) {
                needService.add(m);
            }
        }
        TranslationProvider p = providers.active();
        if (needService.isEmpty() || p == null) return out;

        Map<Long, String> cached = cached(needService.stream().map(Msg::id).toList(), target);
        List<Msg> todo = new ArrayList<>();
        for (Msg m : needService) {
            String c = cached.get(m.id());
            if (c == null) todo.add(m);
            else if (!c.equals(m.text())) out.put(m.id(), c);
        }
        if (todo.isEmpty() || Instant.now().isBefore(pausedUntil)) return out;
        if (todo.size() > 50) todo = todo.subList(todo.size() - 50, todo.size()); // newest first; older ones on the next poll
        try {
            List<String> res = p.translate(todo.stream().map(Msg::text).toList(), target);
            for (int i = 0; i < todo.size(); i++) {
                String t = res.get(i);
                if (t == null || t.isBlank()) continue;
                if (t.length() > 2000) t = t.substring(0, 2000);
                save(todo.get(i).id(), target, t);
                if (!t.equals(todo.get(i).text())) out.put(todo.get(i).id(), t);
            }
        } catch (RuntimeException e) {
            pausedUntil = Instant.now().plusSeconds(BACKOFF_SECONDS);
            log.warn("Chat translation ({}) failed, showing original text: {}", p.name(), e.getMessage());
        }
        return out;
    }

    private Map<Long, String> cached(List<Long> ids, String lang) {
        if (ids.isEmpty()) return Map.of();
        Map<Long, String> m = new LinkedHashMap<>();
        String in = String.join(",", ids.stream().map(String::valueOf).toList());
        jdbc.query("SELECT message_id, body FROM ride_message_translations WHERE lang = ? AND message_id IN (" + in + ")",
                rs -> { m.put(rs.getLong(1), rs.getString(2)); }, lang);
        return m;
    }

    private void save(Long id, String lang, String body) {
        jdbc.update("INSERT INTO ride_message_translations (message_id, lang, body) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", id, lang, body);
    }

    /** Tests only. */
    public void resetBackoff() { pausedUntil = Instant.EPOCH; }
}
