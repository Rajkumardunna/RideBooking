package com.ridebokking.localride;

import com.ridebokking.common.ApiException;
import com.ridebokking.localride.LocalRideRepositories.LocalRideRepository;
import com.ridebokking.localride.LocalRideRepositories.RideMessageRepository;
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
 */
@Service
public class RideChatService {

    static final Set<String> LIVE = Set.of(LocalRide.ACCEPTED, LocalRide.ARRIVED, LocalRide.STARTED);
    static final int MAX_LEN = 500;

    private final LocalRideRepository rides;
    private final RideMessageRepository messages;

    public RideChatService(LocalRideRepository rides, RideMessageRepository messages) {
        this.rides = rides;
        this.messages = messages;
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

    @Transactional(readOnly = true)
    public Map<String, Object> list(Long userId, Long rideId, Long afterId) {
        LocalRide r = ride(rideId);
        String me = roleOf(userId, r);
        List<Map<String, Object>> items = messages.findTop200ByRideIdAndIdGreaterThanOrderByIdAsc(rideId, afterId == null ? 0L : afterId)
                .stream().map(m -> view(m, me)).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("canSend", r.getDriverUserId() != null && LIVE.contains(r.getStatus()));
        out.put("rideStatus", r.getStatus());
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
        return view(messages.save(m), me);
    }

    private static Map<String, Object> view(RideMessage m, String me) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", m.getId());
        v.put("from", m.getSenderRole());
        v.put("mine", m.getSenderRole().equals(me));
        v.put("text", m.getBody());
        v.put("at", m.getCreatedAt());
        return v;
    }
}
