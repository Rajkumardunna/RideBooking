package com.ridebokking.localride;

import com.ridebokking.common.ApiException;
import com.ridebokking.localride.LocalRideRepositories.LocalRideRepository;
import com.ridebokking.localride.LocalRideRepositories.RideMessageRepository;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.translate.ChatTranslator;
import com.ridebokking.user.UserRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * In-ride chat for LocalRide. Only the ride's customer and its assigned driver can read or write.
 * Sending is allowed while the ride is live (ACCEPTED, ARRIVED, STARTED); reading stays possible afterwards.
 * The apps poll {@code GET .../messages?after=<lastId>} every few seconds while the chat is open.
 * The other person's messages are shown in the reader's app language when setting chat.auto_translate is on
 * ({@link ChatTranslator}); "text" is then the translation and "original" what was typed.
 */
@Service
public class RideChatService {

    static final Set<String> LIVE = Set.of(LocalRide.ACCEPTED, LocalRide.ARRIVED, LocalRide.STARTED);
    static final int MAX_LEN = 500;

    private final LocalRideRepository rides;
    private final RideMessageRepository messages;
    private final UserRepository users;
    private final SettingsService settings;
    private final ChatTranslator translator;

    public RideChatService(LocalRideRepository rides, RideMessageRepository messages, UserRepository users,
                           SettingsService settings, ChatTranslator translator) {
        this.rides = rides;
        this.messages = messages;
        this.users = users;
        this.settings = settings;
        this.translator = translator;
    }

    /** CUSTOMER or DRIVER for a participant of this ride; otherwise 404 (do not reveal that the ride exists). */
    String roleOf(Long userId, LocalRide r) {
        if (userId.equals(r.getCustomerUserId())) return RideMessage.CUSTOMER;
        if (userId.equals(r.getDriverUserId())) return RideMessage.DRIVER;
        throw ApiException.notFound("Ride");
    }

    private LocalRide ride(Long rideId) {
        return rides.findById(rideId).orElseThrow(() -> ApiException.notFound("Ride"));
    }

    @Transactional
    public Map<String, Object> list(Long userId, Long rideId, Long afterId) {
        LocalRide r = ride(rideId);
        String me = roleOf(userId, r);
        List<RideMessage> found = messages.findTop200ByRideIdAndIdGreaterThanOrderByIdAsc(rideId, afterId == null ? 0L : afterId);
        Map<Long, String> shown = Map.of();
        boolean auto = settings.getBool("chat.auto_translate", true);
        String lang = ChatTranslator.lang(users.findById(userId).map(u -> u.getPreferredLanguage()).orElse("en"));
        if (auto) {
            List<ChatTranslator.Msg> theirs = found.stream().filter(m -> !m.getSenderRole().equals(me))
                    .map(m -> new ChatTranslator.Msg(m.getId(), m.getSenderRole(), m.getBody())).toList();
            if (!theirs.isEmpty()) shown = translator.translate(theirs, lang);
        }
        Map<Long, String> tr = shown;
        List<Map<String, Object>> items = found.stream().map(m -> view(m, me, tr.get(m.getId()))).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("canSend", r.getDriverUserId() != null && LIVE.contains(r.getStatus()));
        out.put("rideStatus", r.getStatus());
        out.put("language", lang);
        out.put("autoTranslate", auto);
        return out;
    }

    @Transactional
    public Map<String, Object> send(Long userId, Long rideId, String text) {
        LocalRide r = ride(rideId);
        String me = roleOf(userId, r);
        String body = text == null ? "" : text.strip();
        if (body.isEmpty()) throw ApiException.badRequest("EMPTY_MESSAGE", "Type a message");
        if (body.length() > MAX_LEN) throw ApiException.badRequest("MESSAGE_TOO_LONG", "Message is too long (max " + MAX_LEN + " characters)");
        if (r.getDriverUserId() == null || !LIVE.contains(r.getStatus())) {
            throw ApiException.conflict("CHAT_CLOSED", "Chat is available only during the ride");
        }
        RideMessage m = new RideMessage();
        m.setRideId(rideId);
        m.setSenderUserId(userId);
        m.setSenderRole(me);
        m.setBody(body);
        return view(messages.save(m), me, null);
    }

    private static Map<String, Object> view(RideMessage m, String me, String translated) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", m.getId());
        v.put("from", m.getSenderRole());
        v.put("mine", m.getSenderRole().equals(me));
        v.put("text", translated != null ? translated : m.getBody());
        v.put("translated", translated != null);
        if (translated != null) v.put("original", m.getBody());
        v.put("at", m.getCreatedAt());
        return v;
    }
}
