package com.ridebokking.driver;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public final class DriverRepositories {
    private DriverRepositories() {}

    public interface DriverProfileRepository extends JpaRepository<DriverProfile, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from DriverProfile p where p.userId = :userId")
        Optional<DriverProfile> lock(Long userId);

        @Query("select p from DriverProfile p where (:status is null or p.status = :status) order by p.updatedAt desc")
        Page<DriverProfile> searchAll(String status, Pageable pageable);

        @Query("select p from DriverProfile p where (:status is null or p.status = :status) and p.cityId in :cityIds order by p.updatedAt desc")
        Page<DriverProfile> searchInCities(String status, Collection<Long> cityIds, Pageable pageable);

        List<DriverProfile> findBySettlementCycleAndStatusIn(String cycle, Collection<String> statuses);
        List<DriverProfile> findByOnlineTrue();
        long countByStatus(String status);
    }

    public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
        List<Vehicle> findByOwnerUserIdOrderByCreatedAtDesc(Long ownerUserId);
        Optional<Vehicle> findByRegistrationNumber(String reg);
        Page<Vehicle> findByStatusOrderByCreatedAtDesc(String status, Pageable p);
        Page<Vehicle> findAllByOrderByCreatedAtDesc(Pageable p);
    }

    public interface VerificationDocumentRepository extends JpaRepository<VerificationDocument, Long> {
        List<VerificationDocument> findByOwnerTypeAndOwnerIdOrderByCreatedAtDesc(String ownerType, Long ownerId);
        List<VerificationDocument> findByOwnerTypeAndOwnerIdAndDocTypeAndStatusIn(String ownerType, Long ownerId, String docType, Collection<String> statuses);
        List<VerificationDocument> findByUserIdOrderByCreatedAtDesc(Long userId);
        List<VerificationDocument> findByStatusAndExpiresOnLessThanEqualAndExpiryAlertSentAtIsNull(String status, LocalDate day);
        List<VerificationDocument> findByStatusAndExpiresOnBefore(String status, LocalDate day);
        Page<VerificationDocument> findByStatusOrderByCreatedAtAsc(String status, Pageable p);

        /** City Admin queue: paged in the database, so every page is full and totals are right. */
        @org.springframework.data.jpa.repository.Query(
                value = "select d from VerificationDocument d where d.status = :status and d.userId in "
                        + "(select p.userId from DriverProfile p where p.cityId in :cityIds) order by d.createdAt asc",
                countQuery = "select count(d) from VerificationDocument d where d.status = :status and d.userId in "
                        + "(select p.userId from DriverProfile p where p.cityId in :cityIds)")
        Page<VerificationDocument> findByStatusInCities(String status, Collection<Long> cityIds, Pageable p);
    }

    public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, Long> {
        List<SubscriptionPlan> findByVehicleTypeAndActiveTrueOrderByAmountAsc(String vehicleType);
        List<SubscriptionPlan> findAllByOrderByVehicleTypeAscAmountAsc();
    }

    public interface DriverSubscriptionRepository extends JpaRepository<DriverSubscription, Long> {
        List<DriverSubscription> findByDriverUserIdOrderByCreatedAtDesc(Long driverUserId);
        List<DriverSubscription> findByStatusAndEndAtBefore(String status, Instant t);
        List<DriverSubscription> findByStatusAndExpiryNotifiedFalseAndEndAtBefore(String status, Instant t);

        @Query("select s from DriverSubscription s where s.driverUserId = :d and s.status = 'ACTIVE' and s.startAt <= :t and s.endAt > :t order by s.endAt desc")
        List<DriverSubscription> activeAt(Long d, Instant t);

        @Query("select max(s.endAt) from DriverSubscription s where s.driverUserId = :d and s.status = 'ACTIVE'")
        Instant latestEnd(Long d);

        Page<DriverSubscription> findAllByOrderByCreatedAtDesc(Pageable p);
    }

    public interface LedgerRepository extends JpaRepository<LedgerEntry, Long> {
        List<LedgerEntry> findByDriverUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(Long driverUserId, Instant from);
        Page<LedgerEntry> findByDriverUserIdOrderByCreatedAtDesc(Long driverUserId, Pageable p);
        List<LedgerEntry> findByDriverUserIdAndSettleableTrueAndSettlementIdIsNullAndCreatedAtBefore(Long driverUserId, Instant before);
        List<LedgerEntry> findBySettlementId(Long settlementId);
        List<LedgerEntry> findByRideTypeAndRideId(String rideType, Long rideId);

        @Modifying
        @Query("update LedgerEntry e set e.settlementId = null where e.settlementId = :settlementId")
        int release(Long settlementId);

        @Query("select coalesce(sum(e.amount),0) from LedgerEntry e where e.driverUserId = :d and e.settleable = true and e.settlementId is null")
        BigDecimal unsettledBalance(Long d);
    }

    public interface BonusPlanRepository extends JpaRepository<BonusPlan, Long> {
        List<BonusPlan> findByActiveTrueAndValidFromLessThanEqualAndValidToGreaterThanEqual(LocalDate a, LocalDate b);
        List<BonusPlan> findAllByOrderByValidFromDesc();
    }

    public interface DriverBonusRepository extends JpaRepository<DriverBonus, Long> {
        Optional<DriverBonus> findByPlanIdAndDriverUserId(Long planId, Long driverUserId);
        List<DriverBonus> findByDriverUserIdOrderByUpdatedAtDesc(Long driverUserId);
        List<DriverBonus> findByPlanIdOrderByRidesCountedDesc(Long planId);
    }

    public interface SettlementRepository extends JpaRepository<Settlement, Long> {
        List<Settlement> findByDriverUserIdOrderByCreatedAtDesc(Long driverUserId);
        Page<Settlement> findByStatusOrderByCreatedAtDesc(String status, Pageable p);
        Page<Settlement> findAllByOrderByCreatedAtDesc(Pageable p);
    }
}
