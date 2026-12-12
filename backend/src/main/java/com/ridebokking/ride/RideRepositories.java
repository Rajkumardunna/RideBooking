package com.ridebokking.ride;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public final class RideRepositories {
    private RideRepositories() {}

    public interface RatingRepository extends JpaRepository<Rating, Long> {
        boolean existsByRideTypeAndRideIdAndFromUserIdAndToUserId(String rideType, Long rideId, Long from, Long to);
        List<Rating> findByToUserIdOrderByCreatedAtDesc(Long toUserId);
        List<Rating> findByRideTypeAndRideId(String rideType, Long rideId);
    }

    public interface TripShareRepository extends JpaRepository<TripShare, Long> {
        Optional<TripShare> findByToken(String token);
        List<TripShare> findByUserIdOrderByCreatedAtDesc(Long userId);
    }
}
