package com.ridebokking.localride;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.localride.LocalRideRepositories.*;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.ride.RideSafety;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Automatic driver matching for LocalRide.
 * A driver is eligible when: approved, online, not restricted, account active, active approved
 * vehicle of the requested type, fresh location, active subscription (if Admin requires it),
 * not on another ride, not holding another offer, not offered this ride before, not blocked by
 * the customer, and within the match radius. The nearest eligible driver gets the offer.
 * If the driver does not answer in time (or rejects), the next nearest driver is tried.
 */
@Service
public class MatchingService {

    private static final Logger log = LoggerFactory.getLogger(MatchingService.class);

    public record Candidate(Long driverId, Long vehicleId, double lat, double lng, double distanceKm) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final LocalRideRepository rides;
    private final RideOfferRepository offers;
    private final SettingsService settings;
    private final RideRingtones ringtones;
    private final NotificationService notifications;
    private final RideSafety safety;
    private final com.ridebokking.realtime.RealtimePublisher realtime;
    private final TransactionTemplate tx;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager em;

    public MatchingService(NamedParameterJdbcTemplate jdbc, LocalRideRepository rides, RideOfferRepository offers,
                           SettingsService settings, RideRingtones ringtones, NotificationService notifications, RideSafety safety,
                           PlatformTransactionManager txManager, com.ridebokking.realtime.RealtimePublisher realtime) {
        this.realtime = realtime;
        this.jdbc = jdbc;
        this.rides = rides;
        this.offers = offers;
        this.settings = settings;
        this.ringtones = ringtones;
        this.notifications = notifications;
        this.safety = safety;
        this.tx = new TransactionTemplate(txManager);
    }

    /** Eligible drivers nearest first. rideId may be null (used for ETA estimates). */
    public List<Candidate> candidates(String vehicleType, double lat, double lng, Long rideId, Long customerId, Instant now) {
        double radius = settings.getDecimal("localride.match_radius_km", new BigDecimal("5")).doubleValue();
        int freshSeconds = settings.getInt("driver.location_fresh_seconds", 120);
        boolean subRequired = settings.getBool("driver.subscription.required_for_localride", true);
        double dLat = radius / 111.0;
        double dLng = radius / (111.0 * Math.max(0.2, Math.cos(Math.toRadians(lat))));
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("type", vehicleType)
                .addValue("fresh", Timestamp.from(now.minusSeconds(freshSeconds)))
                .addValue("now", Timestamp.from(now))
                .addValue("subOff", !subRequired)
                .addValue("rideId", rideId == null ? -1L : rideId)
                .addValue("customerId", customerId == null ? -1L : customerId)
                .addValue("minLat", lat - dLat).addValue("maxLat", lat + dLat)
                .addValue("minLng", lng - dLng).addValue("maxLng", lng + dLng);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select p.user_id, v.id as vehicle_id, p.current_lat, p.current_lng
                from driver_profiles p
                join vehicles v on v.id = p.active_vehicle_id
                join users u on u.id = p.user_id
                where p.status = 'APPROVED' and p.online = true and p.localride_blocked = false
                  and v.status = 'APPROVED' and v.vehicle_type = :type and u.status = 'ACTIVE'
                  and p.current_lat between :minLat and :maxLat and p.current_lng between :minLng and :maxLng
                  and p.location_updated_at > :fresh
                  and p.user_id <> :customerId
                  and (:subOff = true or exists (select 1 from driver_subscriptions s where s.driver_user_id = p.user_id
                        and s.status = 'ACTIVE' and s.start_at <= :now and s.end_at > :now))
                  and not exists (select 1 from local_rides r where r.driver_user_id = p.user_id and r.status in ('ACCEPTED','ARRIVED','STARTED'))
                  and not exists (select 1 from ride_offers o where o.driver_user_id = p.user_id and o.status = 'OFFERED')
                  and not exists (select 1 from ride_offers o2 where o2.ride_id = :rideId and o2.driver_user_id = p.user_id)
                """, p);
        List<Candidate> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Long driverId = ((Number) r.get("user_id")).longValue();
            double dlat = ((Number) r.get("current_lat")).doubleValue();
            double dlng = ((Number) r.get("current_lng")).doubleValue();
            double km = GeoUtils.distanceKm(lat, lng, dlat, dlng);
            if (km > radius) continue;
            if (customerId != null && safety.blocked(customerId, driverId)) continue;
            out.add(new Candidate(driverId, ((Number) r.get("vehicle_id")).longValue(), dlat, dlng, km));
        }
        out.sort(Comparator.comparingDouble(Candidate::distanceKm));
        return out;
    }

    /**
     * Offers the ride to the next nearest driver. Must be called inside a transaction with the ride locked.
     * Returns the new offer, or null when the ride became NO_DRIVER.
     */
    public RideOffer dispatch(LocalRide ride, Instant now) {
        if (!LocalRide.SEARCHING.equals(ride.getStatus())) return null;
        em.flush(); // the candidate query below is plain SQL: it must see changes made in this transaction
        int max = settings.getInt("localride.max_match_attempts", 5);
        List<Candidate> list = ride.getMatchAttempts() >= max ? List.of()
                : candidates(ride.getVehicleType(), ride.getPickupLat(), ride.getPickupLng(), ride.getId(), ride.getCustomerUserId(), now);
        if (list.isEmpty()) {
            ride.setStatus(LocalRide.NO_DRIVER);
            ride.setCancelledAt(now);
            ride.setCancelReason("No driver available");
            rides.save(ride);
            notifications.notify(ride.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message",
                    "Sorry, no driver is available right now for ride " + ride.getRideRef() + ". Please try again."), "Ride", "{message}");
            return null;
        }
        Candidate c = list.get(0);
        RideOffer o = new RideOffer();
        o.setRideId(ride.getId());
        o.setDriverUserId(c.driverId());
        o.setDistanceKm(BigDecimal.valueOf(c.distanceKm()).setScale(2, RoundingMode.HALF_UP));
        o.setStatus("OFFERED");
        o.setOfferedAt(now);
        o.setExpiresAt(now.plusSeconds(settings.getInt("localride.offer_timeout_seconds", 30)));
        offers.save(o);
        realtime.publishToUser(c.driverId(), "offers", java.util.Map.of("type", "RIDE_OFFER", "offerId", o.getId(),
                "rideId", ride.getId(), "expiresAt", o.getExpiresAt().toString()));
        ride.setMatchAttempts(ride.getMatchAttempts() + 1);
        rides.save(ride);
        notifications.notify(c.driverId(), "RIDE_UPDATE", AuthService.params("message",
                "New " + ride.getVehicleType() + " ride request " + String.format("%.1f", c.distanceKm()) + " km away. Fare about Rs "
                        + ride.getEstFare() + "."), "New ride request", "{message}",
                // Push data: the driver app rings and opens the request even when the phone is locked (Firebase set up)
                java.util.Map.of("type", "RIDE_OFFER", "offerId", String.valueOf(o.getId()), "rideId", String.valueOf(ride.getId()),
                        "channel", ringtones.channel(), "vehicleType", String.valueOf(ride.getVehicleType()), "expiresAt", o.getExpiresAt().toString()));
        return o;
    }

    /** Every 5 seconds: offers past their time limit expire and the next driver is tried. */
    @Scheduled(fixedDelay = 5000, initialDelay = 20000)
    public void scheduledExpiry() {
        expireOffers(Instant.now());
    }

    /** Public so tests can move the clock forward. Each offer is handled in its own transaction. */
    public int expireOffers(Instant now) {
        int n = 0;
        for (RideOffer stale : offers.findByStatusAndExpiresAtBefore("OFFERED", now)) {
            try {
                Boolean done = tx.execute(s -> {
                    LocalRide ride = rides.lock(stale.getRideId()).orElse(null);
                    RideOffer o = offers.findById(stale.getId()).orElse(null);
                    if (ride == null || o == null || !"OFFERED".equals(o.getStatus())) return false;
                    o.setStatus("EXPIRED");
                    o.setRespondedAt(now);
                    offers.save(o);
                    dispatch(ride, now);
                    return true;
                });
                if (Boolean.TRUE.equals(done)) n++;
            } catch (RuntimeException e) {
                log.warn("Could not expire offer {}: {}", stale.getId(), e.getMessage());
            }
        }
        return n;
    }

    /** Pickup ETA in minutes from a distance, using the Admin average city speed. */
    public int etaMinutes(double km) {
        double speed = settings.getDecimal("maps.avg_city_speed_kmph", new BigDecimal("22")).doubleValue();
        return Math.max(1, (int) Math.ceil(km / Math.max(5, speed) * 60));
    }

    public double roadKm(double straightKm) {
        return GeoUtils.estimatedRoadKm(straightKm, settings.getDecimal("maps.road_factor", new BigDecimal("1.3")).doubleValue());
    }

    @Transactional(readOnly = true)
    public Duration offerTimeout() { return Duration.ofSeconds(settings.getInt("localride.offer_timeout_seconds", 30)); }
}
