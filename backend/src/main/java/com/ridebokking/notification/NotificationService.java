package com.ridebokking.notification;

import com.ridebokking.notification.NotificationRepositories.NotificationRepository;
import com.ridebokking.notification.NotificationRepositories.NotificationTemplateRepository;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends a notification by code (for example BOOKING_CONFIRMED) in the user's language.
 * For each active template of that code (IN_APP, PUSH, SMS, EMAIL) one row is saved, so
 * delivery can be tracked. A missing language falls back to English.
 * If no template exists at all, a plain in-app message is saved using the given fallback text.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    /** Provider name of the log-only senders (LogSenders): nothing is delivered. */
    public static final String TEST_PROVIDER = "LOG_TEST";

    private final NotificationRepository repo;
    private final NotificationTemplateRepository templates;
    private final UserRepository users;
    private final Map<String, ChannelSender> senders = new HashMap<>();

    public NotificationService(NotificationRepository repo, NotificationTemplateRepository templates,
                               UserRepository users, List<ChannelSender> senderList) {
        this.repo = repo;
        this.templates = templates;
        this.users = users;
        senderList.forEach(s -> senders.put(s.channel(), s));
    }

    /** Never throws: a notification problem must not break a booking or payment. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notify(Long userId, String code, Map<String, ?> params, String fallbackTitle, String fallbackBody) {
        notify(userId, code, params, fallbackTitle, fallbackBody, Map.of());
    }

    /**
     * Same, with data for the app on the PUSH channel (for example type=RIDE_OFFER, rideId). When the code has no
     * PUSH template but data is given, a push is still sent (a ride request must reach a locked phone).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notify(Long userId, String code, Map<String, ?> params, String fallbackTitle, String fallbackBody,
                       Map<String, String> data) {
        try {
            User user = users.findById(userId).orElse(null);
            if (user == null || User.DELETED.equals(user.getStatus())) return;
            List<NotificationTemplate> list = templates.findByCodeAndLanguageCodeAndActiveTrue(code, user.getPreferredLanguage());
            if (list.isEmpty()) list = templates.findByCodeAndLanguageCodeAndActiveTrue(code, "en");
            if (list.isEmpty()) {
                save(user, code, "IN_APP", render(fallbackTitle, params), render(fallbackBody, params), data);
                if (data != null && !data.isEmpty() && senders.containsKey("PUSH")) {
                    save(user, code, "PUSH", render(fallbackTitle, params), render(fallbackBody, params), data);
                }
                return;
            }
            boolean pushed = false;
            for (NotificationTemplate t : list) {
                save(user, code, t.getChannel(), render(t.getTitle(), params), render(t.getBody(), params), data);
                pushed |= "PUSH".equals(t.getChannel());
            }
            if (!pushed && data != null && !data.isEmpty() && senders.containsKey("PUSH")) {
                save(user, code, "PUSH", render(fallbackTitle, params), render(fallbackBody, params), data);
            }
        } catch (RuntimeException e) {
            log.warn("Notification {} for user {} failed: {}", code, userId, e.getMessage());
        }
    }

    private void save(User user, String code, String channel, String title, String body, Map<String, String> data) {
        Notification n = new Notification();
        n.setUserId(user.getId());
        n.setCode(code);
        n.setChannel(channel);
        n.setTitle(title);
        n.setBody(body);
        if ("IN_APP".equals(channel)) {
            n.setStatus("SENT");
            n.setProvider("IN_APP");
            n.setSentAt(Instant.now());
        } else {
            ChannelSender s = senders.get(channel);
            if (s == null) {
                n.setStatus("FAILED");
                n.setFailureReason("No provider configured for " + channel);
            } else {
                n.setProvider(s.providerName());
                try {
                    if (data == null || data.isEmpty()) s.send(user, title, body);
                    else s.send(user, title, body, data);
                    // A log-only test sender delivers nothing: say so instead of claiming SENT.
                    n.setStatus(TEST_PROVIDER.equals(s.providerName()) ? "TEST_ONLY" : "SENT");
                    n.setSentAt(Instant.now());
                } catch (RuntimeException e) {
                    n.setStatus("FAILED");
                    n.setFailureReason(e.getMessage());
                }
            }
        }
        repo.save(n);
    }

    /** Sends a raw SMS (used for OTP; the OTP text itself is never saved in the database). */
    public void sendSms(User user, String text) {
        ChannelSender s = senders.get("SMS");
        if (s != null) s.send(user, "OTP", text);
    }

    /** Sends an OTP SMS through the configured provider; throws when there is no provider or delivery fails. */
    public void sendSmsOrThrow(User user, String text) {
        ChannelSender s = senders.get("SMS");
        if (s == null) throw new IllegalStateException("No SMS provider configured");
        s.send(user, "OTP", text);
    }

    public boolean smsIsTestOnly() {
        ChannelSender s = senders.get("SMS");
        return s == null || "LOG_TEST".equals(s.providerName());
    }

    static String render(String text, Map<String, ?> params) {
        if (text == null) return "";
        String out = text;
        if (params != null) {
            for (Map.Entry<String, ?> e : params.entrySet()) {
                out = out.replace("{" + e.getKey() + "}", String.valueOf(e.getValue()));
            }
        }
        return out;
    }
}
