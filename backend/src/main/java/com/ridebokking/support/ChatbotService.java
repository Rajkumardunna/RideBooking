package com.ridebokking.support;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.i18n.I18nService;
import com.ridebokking.security.AuthUser;
import com.ridebokking.support.SupportEntities.ChatbotIntent;
import com.ridebokking.support.SupportRepositories.ChatbotIntentRepository;
import com.ridebokking.user.Role;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule-based help chatbot. It matches keywords to Admin-managed answers for the user's role
 * (CUSTOMER, DRIVER, ADMIN) and language. It gives steps and screen names only; it never states
 * facts about a specific booking. If nothing matches, it offers a support ticket.
 */
@Service
public class ChatbotService {

    public static final Set<String> ROLES = Set.of("CUSTOMER", "DRIVER", "ADMIN");

    private final ChatbotIntentRepository intents;
    private final I18nService i18n;
    private final AuditService audit;

    public ChatbotService(ChatbotIntentRepository intents, I18nService i18n, AuditService audit) {
        this.intents = intents;
        this.i18n = i18n;
        this.audit = audit;
    }

    public record ChatReply(boolean matched, String role, String topic, String language, String answer,
                            boolean offerTicket, String suggestedCategory, List<String> topics) {}

    /** Picks the chatbot role the user may use. Asking for a role the user does not have is refused. */
    public String resolveRole(AuthUser user, String requested) {
        boolean admin = user.has(Role.SUPER_ADMIN) || user.has(Role.SUPPORT_ADMIN) || user.has(Role.CITY_ADMIN);
        if (requested == null || requested.isBlank()) return admin ? "ADMIN" : "CUSTOMER";
        String r = requested.toUpperCase(Locale.ROOT);
        switch (r) {
            case "CUSTOMER" -> { return r; }
            case "DRIVER" -> { if (user.has(Role.DRIVER)) return r; }
            case "ADMIN" -> { if (admin) return r; }
            default -> throw ApiException.badRequest("INVALID_ROLE", "Role must be CUSTOMER, DRIVER or ADMIN");
        }
        throw ApiException.forbidden("You cannot use the " + r + " assistant");
    }

    /** "Ticket" is part of most questions ("cancel my ticket"), so on its own it counts least. */
    private static final Set<String> GENERIC_WORDS = Set.of("ticket", "టికెట్", "टिकट");

    public ChatReply ask(AuthUser user, String requestedRole, String language, String message) {
        String role = resolveRole(user, requestedRole);
        String lang = language == null || language.isBlank() ? I18nService.FALLBACK : language;
        List<ChatbotIntent> list = intents.findByRoleAndLanguageCodeAndActiveTrueOrderBySortOrderAsc(role, lang);
        if (list.isEmpty()) {
            lang = I18nService.FALLBACK;
            list = intents.findByRoleAndLanguageCodeAndActiveTrueOrderBySortOrderAsc(role, lang);
        }
        String text = message == null ? "" : message.toLowerCase(Locale.ROOT);
        ChatbotIntent best = null;
        int bestScore = 0;
        for (ChatbotIntent i : list) {
            int score = 0;
            for (String kw : i.getKeywords().split(",")) {
                String k = kw.trim().toLowerCase(Locale.ROOT);
                if (!k.isEmpty() && text.contains(k)) score += GENERIC_WORDS.contains(k) ? 1 : k.length() >= 6 ? 4 : 2; // longer phrases count more
            }
            if (score > bestScore) { bestScore = score; best = i; }
        }
        List<String> topics = list.stream().map(ChatbotIntent::getTopic).distinct().toList();
        if (best == null) {
            return new ChatReply(false, role, null, lang,
                    i18n.text(lang, "chatbot.fallback", "Sorry, I could not understand. You can create a support ticket."),
                    true, "OTHER", topics);
        }
        return new ChatReply(true, role, best.getTopic(), lang, best.getAnswer(), false, categoryFor(best.getTopic()), topics);
    }

    /** Quick-reply chips for the chat screen. */
    public List<ChatbotIntent> topics(AuthUser user, String requestedRole, String language) {
        String role = resolveRole(user, requestedRole);
        List<ChatbotIntent> list = intents.findByRoleAndLanguageCodeAndActiveTrueOrderBySortOrderAsc(role, language == null ? "en" : language);
        return list.isEmpty() ? intents.findByRoleAndLanguageCodeAndActiveTrueOrderBySortOrderAsc(role, "en") : list;
    }

    static String categoryFor(String topic) {
        return switch (topic) {
            case "BOOKING", "PAYMENT", "CANCELLATION", "REFUND", "TICKET", "SUBSCRIPTION", "EARNINGS", "DOCUMENTS" -> topic;
            case "RIDE_SUPPORT" -> "RIDE";
            default -> "OTHER";
        };
    }

    // ---------- Admin: Chatbot Management ----------

    public List<ChatbotIntent> all() { return intents.findAllByOrderByRoleAscSortOrderAscLanguageCodeAsc(); }

    @Transactional
    public ChatbotIntent save(Long id, String role, String topic, String lang, String keywords, String answer,
                              Boolean active, Integer sortOrder, Long actor, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        String r = role.toUpperCase(Locale.ROOT);
        if (!ROLES.contains(r)) throw ApiException.badRequest("INVALID_ROLE", "Role must be CUSTOMER, DRIVER or ADMIN");
        if (!i18n.allLanguages().stream().anyMatch(l -> l.getCode().equals(lang))) throw ApiException.badRequest("INVALID_LANGUAGE", "Unknown language");
        if (Arrays.stream(keywords.split(",")).map(String::trim).allMatch(String::isEmpty)) {
            throw ApiException.badRequest("KEYWORDS_REQUIRED", "Give at least one keyword");
        }
        ChatbotIntent i = id == null ? new ChatbotIntent() : intents.findById(id).orElseThrow(() -> ApiException.notFound("Chatbot answer"));
        String old = id == null ? null : i.getRole() + "/" + i.getTopic() + "/" + i.getLanguageCode() + ": " + i.getAnswer();
        i.setRole(r);
        i.setTopic(topic.trim().toUpperCase(Locale.ROOT));
        i.setLanguageCode(lang);
        i.setKeywords(keywords.trim());
        i.setAnswer(answer.trim());
        if (active != null) i.setActive(active);
        if (sortOrder != null) i.setSortOrder(sortOrder);
        i.setUpdatedBy(actor);
        i.setUpdatedAt(Instant.now());
        intents.save(i);
        audit.record(actor, id == null ? "CHATBOT_ANSWER_CREATED" : "CHATBOT_ANSWER_UPDATED", "CHATBOT_INTENT", i.getId(), old,
                i.getRole() + "/" + i.getTopic() + "/" + i.getLanguageCode() + ": " + i.getAnswer(), reason);
        return i;
    }

    @Transactional
    public void delete(Long id, Long actor, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        ChatbotIntent i = intents.findById(id).orElseThrow(() -> ApiException.notFound("Chatbot answer"));
        intents.delete(i);
        audit.record(actor, "CHATBOT_ANSWER_DELETED", "CHATBOT_INTENT", id, i.getTopic() + ": " + i.getAnswer(), null, reason);
    }
}
