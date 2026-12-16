package com.ridebokking.payment;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public final class PaymentRepositories {
    private PaymentRepositories() {}

    public interface PaymentRepository extends JpaRepository<Payment, Long> {
        Optional<Payment> findByPaymentRef(String ref);
        Optional<Payment> findByIdempotencyKey(String key);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from Payment p where p.paymentRef = :ref")
        Optional<Payment> lockByRef(String ref);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from Payment p where p.id = :id")
        Optional<Payment> lockById(Long id);

        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from Payment p where p.providerOrderId = :orderId")
        Optional<Payment> lockByProviderOrderId(String orderId);

        List<Payment> findByPurposeAndReferenceIdOrderByCreatedAtDesc(String purpose, Long referenceId);

        Optional<Payment> findFirstByPurposeAndReferenceIdAndStatusIn(String purpose, Long referenceId, List<String> statuses);

        Page<Payment> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable p);

        @Query("""
            select p from Payment p
            where (:status is null or p.status = :status) and (:purpose is null or p.purpose = :purpose)
              and (:allCities = true or p.userId in (select dp.userId from DriverProfile dp where dp.cityId in :cities)
                   or p.userId in (select lr.customerUserId from LocalRide lr where lr.cityId in :cities)
                   or p.userId in (select lr2.driverUserId from LocalRide lr2 where lr2.cityId in :cities))
            order by p.createdAt desc
            """)
        Page<Payment> search(String status, String purpose, boolean allCities, List<Long> cities, Pageable p);

        List<Payment> findByStatusAndCreatedAtBefore(String status, Instant before);

        @Query("select p.status, count(p), coalesce(sum(p.amount),0), coalesce(sum(p.refundedAmount),0) from Payment p where p.createdAt >= :from and p.createdAt < :to group by p.status")
        List<Object[]> summary(Instant from, Instant to);
    }

    public interface RefundRepository extends JpaRepository<Refund, Long> {
        List<Refund> findByPaymentIdOrderByCreatedAtDesc(Long paymentId);
        Optional<Refund> findByProviderRefundId(String providerRefundId);
        Page<Refund> findAllByOrderByCreatedAtDesc(Pageable p);
        Page<Refund> findByStatusOrderByCreatedAtDesc(String status, Pageable p);

        /** Refunds of payments made by people of the given cities (city-limited Support Admin). */
        @Query("""
            select r from Refund r where (:status is null or r.status = :status)
              and r.paymentId in (select p.id from Payment p where (:allCities = true or p.userId in (select dp.userId from DriverProfile dp where dp.cityId in :cities)
                   or p.userId in (select lr.customerUserId from LocalRide lr where lr.cityId in :cities)
                   or p.userId in (select lr2.driverUserId from LocalRide lr2 where lr2.cityId in :cities)))
            order by r.createdAt desc
            """)
        Page<Refund> searchInCities(String status, boolean allCities, List<Long> cities, Pageable p);

        @Query("select coalesce(sum(r.amount),0) from Refund r where r.status = 'COMPLETED' and r.processedAt >= :from and r.processedAt < :to")
        BigDecimal completedBetween(Instant from, Instant to);
    }

    public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, Long> {
        boolean existsByProviderAndEventId(String provider, String eventId);
    }
}
