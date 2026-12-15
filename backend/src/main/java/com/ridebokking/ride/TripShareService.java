package com.ridebokking.ride;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.ride.RideRepositories.TripShareRepository;
import com.ridebokking.user.User;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trusted-contact trip sharing. The rider creates a secret link; anyone with the link can see
 * the ride status and the driver's live location until the link expires or the ride ends.
 * The link never shows phone numbers.
 */
@Service
public class TripShareService {

    private static final Logger log = LoggerFactory.getLogger(TripShareService.class);

    private final TripShareRepository shares;
    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final String linkBase;

    public TripShareService(TripShareRepository shares, JdbcTemplate jdbc, SettingsService settings, NotificationService notifications,
                            @Value("${rb.public.customer-web-url:}") String customerWebUrl) {
        this.shares = shares;
        this.jdbc = jdbc;
        this.settings = settings;
        this.notifications = notifications;
        this.linkBase = customerWebUrl == null ? "" : customerWebUrl.trim().replaceAll("/+$", "");
    }

    /** Absolute link to the customer website's share page, or null when the website URL is not configured. */
    String shareUrl(String token) { return linkBase.isEmpty() ? null : linkBase + "/share/" + token; }

    @Transactional
    public TripShare create(Long userId, String rideType, Long rideId, String contactName, String contactPhone) {
        if (!isParticipant(userId, rideType, rideId)) throw ApiException.notFound("Ride");
        if (contactPhone != null && !contactPhone.isBlank() && !contactPhone.matches("^[6-9][0-9]{9}$")) {
            throw ApiException.badRequest("INVALID_PHONE", "Enter a valid 10-digit mobile number");
        }
        TripShare s = new TripShare();
        s.setToken(Refs.token(24));
        s.setUserId(userId);
        s.setRideType(rideType);
        s.setRideId(rideId);
        s.setContactName(contactName);
        s.setContactPhone(contactPhone == null || contactPhone.isBlank() ? null : contactPhone);
        s.setExpiresAt(Instant.now().plus(Duration.ofHours(settings.getInt("localride.share_link_hours", 6))));
        shares.save(s);
        s.setShareUrl(shareUrl(s.getToken()));
        if (s.getContactPhone() != null && s.getShareUrl() == null) {
            log.warn("Trip share SMS not sent: RB_PUBLIC_CUSTOMER_WEB_URL is not set, so there is no link to send");
        } else if (s.getContactPhone() != null) {
            User contact = new User();
            contact.setId(-1L);
            contact.setPhone(s.getContactPhone());
            notifications.sendSms(contact, "RideBooking: your contact shared a live trip with you. Track: " + s.getShareUrl());
        }
        return s;
    }

    @Transactional
    public void revoke(Long userId, Long shareId) {
        TripShare s = shares.findById(shareId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Share link"));
        s.setRevokedAt(Instant.now());
        shares.save(s);
    }

    private boolean isParticipant(Long userId, String rideType, Long rideId) {
        if ("LOCAL".equals(rideType)) {
            Integer n = jdbc.queryForObject("select count(*) from local_rides where id = ? and (customer_user_id = ? or driver_user_id = ?) and status in ('SEARCHING','ACCEPTED','ARRIVED','STARTED')",
                    Integer.class, rideId, userId, userId);
            return n != null && n > 0;
        }
        if ("FRIENDLY".equals(rideType)) {
            Integer n = jdbc.queryForObject("""
                    select count(*) from fr_trips t where t.id = ? and t.status in ('OPEN','FULL','STARTED') and (t.driver_user_id = ?
                      or exists (select 1 from fr_seat_requests r where r.trip_id = t.id and r.passenger_user_id = ? and r.status = 'ACCEPTED'))
                    """, Integer.class, rideId, userId, userId);
            return n != null && n > 0;
        }
        throw ApiException.badRequest("INVALID_RIDE_TYPE", "rideType must be LOCAL or FRIENDLY");
    }

    /** Public view for the link. Returns 404 when expired, revoked or the ride is over. */
    public Map<String, Object> publicView(String token) {
        TripShare s = shares.findByToken(token).orElseThrow(() -> ApiException.notFound("Share link"));
        if (s.getRevokedAt() != null || s.getExpiresAt().isBefore(Instant.now())) throw ApiException.notFound("Share link");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rideType", s.getRideType());
        if ("LOCAL".equals(s.getRideType())) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    select r.ride_ref, r.status, r.pickup_address, r.drop_address, r.pickup_lat, r.pickup_lng, r.drop_lat, r.drop_lng,
                           u.full_name, v.registration_number, v.vehicle_type, v.color, v.make, v.model,
                           p.current_lat, p.current_lng, p.location_updated_at
                    from local_rides r left join users u on u.id = r.driver_user_id left join vehicles v on v.id = r.vehicle_id
                    left join driver_profiles p on p.user_id = r.driver_user_id where r.id = ?
                    """, s.getRideId());
            if (rows.isEmpty()) throw ApiException.notFound("Share link");
            Map<String, Object> r = rows.get(0);
            String status = (String) r.get("status");
            if (status.startsWith("CANCELLED") || "NO_DRIVER".equals(status)) throw ApiException.notFound("Share link");
            out.put("rideRef", r.get("ride_ref"));
            out.put("status", status);
            out.put("pickup", Map.of("address", String.valueOf(r.get("pickup_address")), "lat", r.get("pickup_lat"), "lng", r.get("pickup_lng")));
            out.put("drop", Map.of("address", String.valueOf(r.get("drop_address")), "lat", r.get("drop_lat"), "lng", r.get("drop_lng")));
            putDriver(out, r, !"COMPLETED".equals(status));
        } else {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    select t.status, t.from_text, t.to_text, t.departure_at, u.full_name, v.registration_number, v.vehicle_type, v.color,
                           v.make, v.model, p.current_lat, p.current_lng, p.location_updated_at
                    from fr_trips t join users u on u.id = t.driver_user_id join vehicles v on v.id = t.vehicle_id
                    left join driver_profiles p on p.user_id = t.driver_user_id where t.id = ?
                    """, s.getRideId());
            if (rows.isEmpty()) throw ApiException.notFound("Share link");
            Map<String, Object> r = rows.get(0);
            if ("CANCELLED".equals(r.get("status"))) throw ApiException.notFound("Share link");
            out.put("status", r.get("status"));
            out.put("from", r.get("from_text"));
            out.put("to", r.get("to_text"));
            out.put("departureAt", r.get("departure_at"));
            putDriver(out, r, "STARTED".equals(r.get("status")));
        }
        out.put("linkExpiresAt", s.getExpiresAt());
        return out;
    }

    private static void putDriver(Map<String, Object> out, Map<String, Object> r, boolean showLocation) {
        if (r.get("full_name") != null) {
            String first = String.valueOf(r.get("full_name")).split(" ")[0];
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("firstName", first);
            d.put("vehicle", r.get("vehicle_type") + " " + r.get("registration_number") + " " + (r.get("color") == null ? "" : r.get("color")));
            if (showLocation && r.get("current_lat") != null) {
                d.put("lat", r.get("current_lat"));
                d.put("lng", r.get("current_lng"));
                d.put("locationUpdatedAt", r.get("location_updated_at"));
            }
            out.put("driver", d);
        }
    }
}
