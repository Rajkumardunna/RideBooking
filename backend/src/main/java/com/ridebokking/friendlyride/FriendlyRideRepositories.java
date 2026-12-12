package com.ridebokking.friendlyride;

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

public final class FriendlyRideRepositories {
    private FriendlyRideRepositories() {}

    public interface FrTripRepository extends JpaRepository<FrTrip, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select t from FrTrip t where t.id = :id")
        Optional<FrTrip> lock(Long id);

        @Query("""
            select t from FrTrip t where t.fromCityId = :from and t.toCityId = :to and t.status = 'OPEN'
              and t.departureAt >= :start and t.departureAt < :end and t.availableSeats >= :seats
            order by t.departureAt asc
            """)
        List<FrTrip> search(Long from, Long to, Instant start, Instant end, int seats);

        List<FrTrip> findByDriverUserIdOrderByDepartureAtDesc(Long driverUserId);

        @Query("select t from FrTrip t where (:status is null or t.status = :status) order by t.departureAt desc")
        Page<FrTrip> adminAll(String status, Pageable p);

        @Query("select t from FrTrip t where (:status is null or t.status = :status) and (t.fromCityId in :cityIds or t.toCityId in :cityIds) order by t.departureAt desc")
        Page<FrTrip> adminInCities(String status, Collection<Long> cityIds, Pageable p);

        /** Reports: trips departing in [start, end). */
        List<FrTrip> findByDepartureAtGreaterThanEqualAndDepartureAtLessThan(Instant start, Instant end);
    }

    public interface FrSeatRequestRepository extends JpaRepository<FrSeatRequest, Long> {
        List<FrSeatRequest> findByTripIdOrderByCreatedAtAsc(Long tripId);
        List<FrSeatRequest> findByTripIdAndStatusIn(Long tripId, Collection<String> statuses);
        List<FrSeatRequest> findByPassengerUserIdOrderByCreatedAtDesc(Long passengerUserId);
        List<FrSeatRequest> findByTripIdAndPassengerUserIdAndStatusIn(Long tripId, Long passengerUserId, Collection<String> statuses);
        List<FrSeatRequest> findByStatusInAndOfferExpiresAtBefore(Collection<String> statuses, Instant t);
    }

    public interface FrNegotiationRepository extends JpaRepository<FrNegotiation, Long> {
        List<FrNegotiation> findByRequestIdOrderByCreatedAtAsc(Long requestId);
    }
}
