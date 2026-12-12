package com.ridebokking.ride;

import com.ridebokking.common.ApiException;
import com.ridebokking.ride.RideRepositories.RatingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ratings for LocalRide and FriendlyRide. Only people who were on a COMPLETED ride can rate,
 * and each person rates each other person once per ride.
 */
@Service
public class RatingService {

    private final RatingRepository ratings;
    private final JdbcTemplate jdbc;

    public RatingService(RatingRepository ratings, JdbcTemplate jdbc) {
        this.ratings = ratings;
        this.jdbc = jdbc;
    }

    @Transactional
    public Rating rate(Long fromUser, String rideType, Long rideId, Long toUserParam, int stars, String comment) {
        if (stars < 1 || stars > 5) throw ApiException.badRequest("INVALID_RATING", "Rating must be 1 to 5 stars");
        Long toUser;
        boolean toDriver;
        if ("LOCAL".equals(rideType)) {
            List<Map<String, Object>> rows = jdbc.queryForList("select customer_user_id, driver_user_id, status from local_rides where id = ?", rideId);
            if (rows.isEmpty()) throw ApiException.notFound("Ride");
            Map<String, Object> r = rows.get(0);
            Long customer = ((Number) r.get("customer_user_id")).longValue();
            Long driver = r.get("driver_user_id") == null ? null : ((Number) r.get("driver_user_id")).longValue();
            if (!"COMPLETED".equals(r.get("status"))) throw ApiException.badRequest("RIDE_NOT_COMPLETED", "Only completed rides can be rated");
            if (fromUser.equals(customer)) { toUser = driver; toDriver = true; }
            else if (fromUser.equals(driver)) { toUser = customer; toDriver = false; }
            else throw ApiException.notFound("Ride");
        } else if ("FRIENDLY".equals(rideType)) {
            List<Map<String, Object>> rows = jdbc.queryForList("select driver_user_id, status from fr_trips where id = ?", rideId);
            if (rows.isEmpty()) throw ApiException.notFound("Trip");
            Long driver = ((Number) rows.get(0).get("driver_user_id")).longValue();
            if (!"COMPLETED".equals(rows.get(0).get("status"))) throw ApiException.badRequest("RIDE_NOT_COMPLETED", "Only completed trips can be rated");
            if (fromUser.equals(driver)) {
                if (toUserParam == null || !isAcceptedPassenger(rideId, toUserParam)) throw ApiException.badRequest("NOT_A_PASSENGER", "Choose a passenger of this trip");
                toUser = toUserParam;
                toDriver = false;
            } else if (isAcceptedPassenger(rideId, fromUser)) {
                toUser = driver;
                toDriver = true;
            } else {
                throw ApiException.notFound("Trip");
            }
        } else {
            throw ApiException.badRequest("INVALID_RIDE_TYPE", "rideType must be LOCAL or FRIENDLY");
        }
        if (toUser == null) throw ApiException.badRequest("NOTHING_TO_RATE", "There is nobody to rate on this ride");
        if (ratings.existsByRideTypeAndRideIdAndFromUserIdAndToUserId(rideType, rideId, fromUser, toUser)) {
            throw ApiException.conflict("ALREADY_RATED", "You already rated this ride");
        }
        Rating r = new Rating();
        r.setRideType(rideType);
        r.setRideId(rideId);
        r.setFromUserId(fromUser);
        r.setToUserId(toUser);
        r.setRating(stars);
        r.setComment(comment == null ? null : comment.trim());
        ratings.saveAndFlush(r); // flush: the average below is computed with plain SQL
        if (toDriver) refreshDriverRating(toUser);
        return r;
    }

    private boolean isAcceptedPassenger(Long tripId, Long userId) {
        Integer n = jdbc.queryForObject("select count(*) from fr_seat_requests where trip_id = ? and passenger_user_id = ? and status = 'ACCEPTED'",
                Integer.class, tripId, userId);
        return n != null && n > 0;
    }

    /** Average of the ratings this person received as a driver. */
    public void refreshDriverRating(Long driverId) {
        Map<String, Object> row = jdbc.queryForMap("""
                select coalesce(avg(r.rating),0) as a, count(*) as c from ratings r
                where r.to_user_id = ? and (
                  (r.ride_type = 'LOCAL' and exists (select 1 from local_rides l where l.id = r.ride_id and l.driver_user_id = r.to_user_id))
                  or (r.ride_type = 'FRIENDLY' and exists (select 1 from fr_trips t where t.id = r.ride_id and t.driver_user_id = r.to_user_id)))
                """, driverId);
        BigDecimal avg = new BigDecimal(row.get("a").toString()).setScale(2, RoundingMode.HALF_UP);
        int count = ((Number) row.get("c")).intValue();
        jdbc.update("update driver_profiles set rating_avg = ?, rating_count = ? where user_id = ?", avg, count, driverId);
    }

    public Map<String, Object> summary(Long userId) {
        Map<String, Object> row = jdbc.queryForMap("select coalesce(avg(rating),0) as a, count(*) as c from ratings where to_user_id = ?", userId);
        return Map.of("average", new BigDecimal(row.get("a").toString()).setScale(2, RoundingMode.HALF_UP), "count", ((Number) row.get("c")).intValue());
    }
}
