package com.ridebokking.localride;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public final class LocalRideRepositories {
    private LocalRideRepositories() {}

    public interface FareConfigRepository extends JpaRepository<FareConfig, Long> {
        Optional<FareConfig> findByCityIdAndVehicleType(Long cityId, String vehicleType);
        List<FareConfig> findByCityIdAndActiveTrueOrderByVehicleTypeAsc(Long cityId);
        List<FareConfig> findByActiveTrue();
        List<FareConfig> findAllByOrderByCityIdAscVehicleTypeAsc();
    }

    public interface LocalRideRepository extends JpaRepository<LocalRide, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select r from LocalRide r where r.id = :id")
        Optional<LocalRide> lock(Long id);

        List<LocalRide> findByCustomerUserIdAndStatusIn(Long customerUserId, Collection<String> statuses);
        boolean existsByCustomerUserIdAndStatus(Long customerUserId, String status);
        List<LocalRide> findByDriverUserIdAndStatusIn(Long driverUserId, Collection<String> statuses);
        Page<LocalRide> findByCustomerUserIdOrderByRequestedAtDesc(Long customerUserId, Pageable p);
        Page<LocalRide> findByDriverUserIdOrderByRequestedAtDesc(Long driverUserId, Pageable p);
        List<LocalRide> findByCustomerUserIdAndCancellationFeeGreaterThanAndFeeSettledFalse(Long customerUserId, java.math.BigDecimal zero);

        @Query("select r from LocalRide r where (:status is null or r.status = :status) order by r.requestedAt desc")
        Page<LocalRide> adminAll(String status, Pageable p);

        @Query("select r from LocalRide r where (:status is null or r.status = :status) and r.cityId in :cityIds order by r.requestedAt desc")
        Page<LocalRide> adminInCities(String status, Collection<Long> cityIds, Pageable p);

        /** Reports: rides requested in [start, end). */
        List<LocalRide> findByRequestedAtGreaterThanEqualAndRequestedAtLessThan(Instant start, Instant end);
    }

    public interface RideOfferRepository extends JpaRepository<RideOffer, Long> {
        List<RideOffer> findByStatusAndExpiresAtBefore(String status, Instant t);
        List<RideOffer> findByDriverUserIdAndStatus(Long driverUserId, String status);
        List<RideOffer> findByRideIdOrderByOfferedAtAsc(Long rideId);
        List<RideOffer> findByRideIdAndStatus(Long rideId, String status);
    }

    public interface RideLocationPointRepository extends JpaRepository<RideLocationPoint, Long> {
        List<RideLocationPoint> findByRideIdOrderByRecordedAtAsc(Long rideId);
    }

    public interface RideMessageRepository extends JpaRepository<RideMessage, Long> {
        List<RideMessage> findTop200ByRideIdAndIdGreaterThanOrderByIdAsc(Long rideId, Long afterId);
    }
}
