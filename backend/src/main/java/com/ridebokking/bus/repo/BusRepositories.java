package com.ridebokking.bus.repo;

import com.ridebokking.bus.domain.*;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public final class BusRepositories {
    private BusRepositories() {}

    public interface OperatorRepository extends JpaRepository<BusOperator, Long> {
        List<BusOperator> findByStatusOrderByCreatedAtDesc(String status);
        List<BusOperator> findAllByOrderByCreatedAtDesc();
    }

    public interface StaffRepository extends JpaRepository<OperatorStaff, Long> {
        List<OperatorStaff> findByUserIdAndActiveTrue(Long userId);
        List<OperatorStaff> findByOperatorIdOrderByIdAsc(Long operatorId);
        Optional<OperatorStaff> findByOperatorIdAndUserId(Long operatorId, Long userId);
        long countByUserIdAndActiveTrue(Long userId);
    }

    public interface LayoutRepository extends JpaRepository<SeatLayout, Long> {
        List<SeatLayout> findByOperatorIdOrderByIdAsc(Long operatorId);
    }

    public interface LayoutSeatRepository extends JpaRepository<LayoutSeat, Long> {
        List<LayoutSeat> findByLayoutIdOrderByDeckAscRowNoAscColNoAsc(Long layoutId);
        long countByLayoutId(Long layoutId);
    }

    public interface BusRepository extends JpaRepository<Bus, Long> {
        List<Bus> findByOperatorIdOrderByIdAsc(Long operatorId);
        Optional<Bus> findByRegistrationNumberIgnoreCase(String reg);
    }

    public interface RouteRepository extends JpaRepository<BusRoute, Long> {
        List<BusRoute> findByOperatorIdOrderByIdAsc(Long operatorId);
        List<BusRoute> findByActiveTrue();
    }

    public interface StopRepository extends JpaRepository<RouteStop, Long> {
        List<RouteStop> findByRouteIdOrderByMinutesFromStartAsc(Long routeId);
        List<RouteStop> findByStopTypeAndLatitudeIsNotNull(String stopType);
    }

    public interface TripRepository extends JpaRepository<BusTrip, Long> {
        @Query("""
            select t from BusTrip t where t.fromCityId = :from and t.toCityId = :to
              and t.departureAt >= :start and t.departureAt < :end and t.status in ('SCHEDULED','DELAYED','BOARDING')
              and t.published = true
            order by t.departureAt
            """)
        List<BusTrip> searchWindow(Long from, Long to, Instant start, Instant end);

        @Query("select t from BusTrip t where t.operatorId = :op and t.departureAt >= :start and t.departureAt < :end order by t.departureAt")
        List<BusTrip> forOperator(Long op, Instant start, Instant end);

        @Query("select t from BusTrip t where t.busId = :busId and t.status = 'SCHEDULED' and t.departureAt > :now order by t.departureAt")
        List<BusTrip> upcomingForBus(Long busId, Instant now);

        @Query("select count(t) > 0 from BusTrip t where t.busId = :busId and t.status <> 'CANCELLED' and t.departureAt < :end and t.arrivalAt > :start")
        boolean busBusy(Long busId, Instant start, Instant end);

        @Query("select t from BusTrip t where t.reminderSent = false and t.status in ('SCHEDULED','DELAYED','BOARDING') and t.departureAt > :now and t.departureAt <= :until")
        List<BusTrip> needingReminder(Instant now, Instant until);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select t from BusTrip t where t.id = :id")
        Optional<BusTrip> lockById(Long id);
    }

    public interface TripSeatRepository extends JpaRepository<TripSeat, Long> {
        List<TripSeat> findByTripIdOrderByDeckAscRowNoAscColNoAsc(Long tripId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from TripSeat s where s.tripId = :tripId order by s.seatNumber")
        List<TripSeat> lockAll(Long tripId);

        /** Row locks taken in seat-number order, so two customers can never deadlock or double book. */
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from TripSeat s where s.tripId = :tripId and s.seatNumber in :seats order by s.seatNumber")
        List<TripSeat> lockSeats(Long tripId, Collection<String> seats);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from TripSeat s where s.id in :ids order by s.seatNumber")
        List<TripSeat> lockByIds(Collection<Long> ids);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from TripSeat s where s.tripId = :tripId and s.status = 'AVAILABLE' order by s.deck, s.rowNo, s.colNo")
        List<TripSeat> lockAvailable(Long tripId);

        @Query("select s.id from TripSeat s where s.status = 'LOCKED' and s.lockExpiresAt < :now")
        List<Long> expiredLockIds(Instant now);

        @Query("select s.tripId, count(s) from TripSeat s where s.tripId in :tripIds and s.status = 'AVAILABLE' group by s.tripId")
        List<Object[]> availableCounts(Collection<Long> tripIds);

        @Query("select s.tripId, count(s) from TripSeat s where s.tripId in :tripIds group by s.tripId")
        List<Object[]> totalCounts(Collection<Long> tripIds);

        @Query("select count(s) from TripSeat s where s.tripId = :tripId and (s.status = 'AVAILABLE' or (s.status = 'LOCKED' and s.bookingId is null and s.lockExpiresAt < :now))")
        long countFree(Long tripId, Instant now);

        List<TripSeat> findByTripIdAndStatusAndLockedByUserIdAndBookingIdIsNull(Long tripId, String status, Long userId);

        List<TripSeat> findByBookingId(Long bookingId);
    }

    public interface PricingRuleRepository extends JpaRepository<PricingRule, Long> {
        @Query("select r from PricingRule r where r.active = true and (r.operatorId is null or r.operatorId = :op) and (r.routeId is null or r.routeId = :route)")
        List<PricingRule> applicable(Long op, Long route);
        List<PricingRule> findByOperatorIdOrderByIdDesc(Long operatorId);
        List<PricingRule> findAllByOrderByIdDesc();
    }

    public interface OfferRepository extends JpaRepository<BusOffer, Long> {
        Optional<BusOffer> findByCodeIgnoreCase(String code);
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select o from BusOffer o where o.id = :id")
        Optional<BusOffer> lockById(Long id);
        @Query("select o from BusOffer o where o.active = true and o.validFrom <= :now and o.validTo > :now order by o.validTo")
        List<BusOffer> currentlyValid(Instant now);
        List<BusOffer> findAllByOrderByIdDesc();
    }

    public interface OfferUsageRepository extends JpaRepository<OfferUsage, Long> {
        long countByOfferIdAndUserId(Long offerId, Long userId);
        Optional<OfferUsage> findByBookingId(Long bookingId);
    }

    public interface CancellationRuleRepository extends JpaRepository<CancellationRule, Long> {
        List<CancellationRule> findByOperatorIdAndActiveTrueOrderByHoursBeforeMinDesc(Long operatorId);
        List<CancellationRule> findByOperatorIdIsNullAndActiveTrueOrderByHoursBeforeMinDesc();
        List<CancellationRule> findByOperatorId(Long operatorId);
        List<CancellationRule> findByOperatorIdIsNull();
    }

    public interface BookingRepository extends JpaRepository<BusBooking, Long> {
        Optional<BusBooking> findByBookingRef(String ref);
        Optional<BusBooking> findByTicketToken(String token);
        Page<BusBooking> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable p);
        List<BusBooking> findByTripId(Long tripId);
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select b from BusBooking b where b.id = :id")
        Optional<BusBooking> lockById(Long id);
        @Query("select b.id from BusBooking b where b.status = 'PENDING_PAYMENT' and b.expiresAt < :now")
        List<Long> expiredPending(Instant now);
        long countByUserIdAndStatusIn(Long userId, Collection<String> statuses);
        /** Birthday tickets used for that year's birthday, with unpaid bookings that still hold seats counted too. */
        @Query("select coalesce(sum(b.birthdayTickets), 0) from BusBooking b where b.userId = :userId and b.birthdayYear = :year and b.status in ('PENDING_PAYMENT','CONFIRMED','PARTIALLY_CANCELLED','CANCELLED')")
        long birthdayTicketsUsed(Long userId, int year);
        @Query("""
            select b from BusBooking b where (cast(:status as string) is null or b.status = :status)
              and (cast(:ref as string) is null or b.bookingRef = :ref)
              and (:opFilter = false or b.tripId in (select t.id from BusTrip t where t.operatorId = :op))
            order by b.createdAt desc
            """)
        Page<BusBooking> adminSearch(String status, String ref, boolean opFilter, Long op, Pageable p);
        /** Admin list: like adminSearch, and for a city-limited admin only trips whose route starts or ends in one of their cities. */
        @Query("""
            select b from BusBooking b where (cast(:status as string) is null or b.status = :status)
              and (cast(:ref as string) is null or b.bookingRef = :ref)
              and (:opFilter = false or b.tripId in (select t.id from BusTrip t where t.operatorId = :op))
              and (:allCities = true or b.tripId in (select t.id from BusTrip t, BusRoute r where t.routeId = r.id
                   and (r.fromCityId in :cities or r.toCityId in :cities)))
            order by b.createdAt desc
            """)
        Page<BusBooking> adminSearchInCities(String status, String ref, boolean opFilter, Long op, boolean allCities, Collection<Long> cities, Pageable p);
        List<BusBooking> findByCorporateAccountIdOrderByCreatedAtDesc(Long accountId);
    }

    public interface PassengerRepository extends JpaRepository<BookingPassenger, Long> {
        List<BookingPassenger> findByBookingIdOrderByIdAsc(Long bookingId);
        List<BookingPassenger> findByTripIdAndStatusOrderBySeatNumberAsc(Long tripId, String status);
        Optional<BookingPassenger> findByQrToken(String token);
        Optional<BookingPassenger> findByTicketNo(String ticketNo);
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from BookingPassenger p where p.id in :ids order by p.id")
        List<BookingPassenger> lockByIds(Collection<Long> ids);
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from BookingPassenger p where p.bookingId = :bookingId order by p.id")
        List<BookingPassenger> lockByBooking(Long bookingId);
        @Query("select p from BookingPassenger p where p.holderUserId = :userId and p.status = 'CONFIRMED' order by p.createdAt desc")
        List<BookingPassenger> activeTicketsOf(Long userId);
    }

    public interface BoardingScanRepository extends JpaRepository<BoardingScan, Long> {}

    public interface SavedPassengerRepository extends JpaRepository<SavedPassenger, Long> {
        List<SavedPassenger> findByUserIdOrderByNameAsc(Long userId);
    }

    public interface SearchHistoryRepository extends JpaRepository<SearchHistory, Long> {
        List<SearchHistory> findTop20ByUserIdOrderByCreatedAtDesc(Long userId);
    }

    public interface ResaleRepository extends JpaRepository<ResaleListing, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select l from ResaleListing l where l.id = :id")
        Optional<ResaleListing> lockById(Long id);
        @Query("select l from ResaleListing l where l.passengerId = :pid and l.status in ('ACTIVE','LOCKED')")
        Optional<ResaleListing> openForPassenger(Long pid);
        @Query("select l from ResaleListing l where l.status = 'ACTIVE' and (cast(:tripId as long) is null or l.tripId = :tripId) and l.tripId in (select t.id from BusTrip t where t.departureAt > :now) order by l.createdAt desc")
        List<ResaleListing> activeListings(Long tripId, Instant now);
        List<ResaleListing> findBySellerUserIdOrderByCreatedAtDesc(Long sellerId);
        @Query("select l.id from ResaleListing l where l.status in ('ACTIVE','LOCKED') and l.tripId in (select t.id from BusTrip t where t.departureAt <= :now)")
        List<Long> openAfterDeparture(Instant now);
        List<ResaleListing> findByTripIdAndStatusIn(Long tripId, Collection<String> statuses);
        /** Admin overview across all trips (newest first). */
        List<ResaleListing> findTop200ByOrderByCreatedAtDesc();
        List<ResaleListing> findTop200ByStatusOrderByCreatedAtDesc(String status);
        /** Same list for a city-limited admin: trips whose route starts or ends in one of their cities. */
        @Query("""
            select l from ResaleListing l where (cast(:status as string) is null or l.status = :status)
              and l.tripId in (select t.id from BusTrip t where t.routeId in
                (select r.id from BusRoute r where r.fromCityId in :cities or r.toCityId in :cities))
            order by l.createdAt desc
            """)
        List<ResaleListing> newestInCities(String status, Collection<Long> cities, org.springframework.data.domain.Pageable page);
    }

    public interface WaitlistRepository extends JpaRepository<WaitlistEntry, Long> {
        @Query("select w from WaitlistEntry w where w.tripId = :tripId and w.status = 'WAITING' order by w.priority desc, w.createdAt asc, w.id asc")
        List<WaitlistEntry> waitingQueue(Long tripId);
        @Query("select w from WaitlistEntry w where w.tripId = :tripId and w.userId = :userId and w.status in ('WAITING','OFFERED')")
        Optional<WaitlistEntry> openFor(Long tripId, Long userId);
        List<WaitlistEntry> findByUserIdOrderByCreatedAtDesc(Long userId);
        @Query("select w from WaitlistEntry w where w.status = 'OFFERED' and w.offerExpiresAt < :now")
        List<WaitlistEntry> expiredOffers(Instant now);
        List<WaitlistEntry> findByTripIdAndStatusIn(Long tripId, Collection<String> statuses);
    }

    public interface LoyaltyAccountRepository extends JpaRepository<LoyaltyAccount, Long> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select a from LoyaltyAccount a where a.userId = :userId")
        Optional<LoyaltyAccount> lockByUser(Long userId);
    }

    public interface LoyaltyTxnRepository extends JpaRepository<LoyaltyTransaction, Long> {
        List<LoyaltyTransaction> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
        @Query("select t from LoyaltyTransaction t where t.userId = :userId and t.remaining > 0 and (t.expiresAt is null or t.expiresAt > :now) order by t.expiresAt asc nulls last, t.id asc")
        List<LoyaltyTransaction> openEarnings(Long userId, Instant now);
        @Query("select t from LoyaltyTransaction t where t.remaining > 0 and t.expiresAt < :now")
        List<LoyaltyTransaction> expired(Instant now);
        Optional<LoyaltyTransaction> findFirstByUserIdAndTxnTypeAndReference(Long userId, String type, String reference);
        boolean existsByUserIdAndTxnTypeAndReference(Long userId, String type, String reference);
    }

    public interface InsurancePartnerRepository extends JpaRepository<InsurancePartner, Long> {}

    public interface CorporateAccountRepository extends JpaRepository<CorporateAccount, Long> {}

    public interface CorporateMemberRepository extends JpaRepository<CorporateMember, Long> {
        Optional<CorporateMember> findByAccountIdAndUserIdAndActiveTrue(Long accountId, Long userId);
        List<CorporateMember> findByAccountId(Long accountId);
        List<CorporateMember> findByUserIdAndActiveTrue(Long userId);
    }

    public interface RatingRepository extends JpaRepository<BusRating, Long> {
        boolean existsByBookingId(Long bookingId);
        @Query("select avg(r.rating), count(r) from BusRating r where r.operatorId = :op")
        List<Object[]> stats(Long op);
    }

    public interface SettlementRepository extends JpaRepository<OperatorSettlement, Long> {
        List<OperatorSettlement> findByOperatorIdOrderByPeriodStartDesc(Long operatorId);
        List<OperatorSettlement> findAllByOrderByCreatedAtDesc();
        Optional<OperatorSettlement> findByOperatorIdAndPeriodStartAndPeriodEnd(Long op, java.time.LocalDate s, java.time.LocalDate e);
    }

    /** Native aggregate queries for analytics and settlements. */
    public interface BusStatsRepository extends org.springframework.data.repository.Repository<BusTrip, Long> {
        /**
         * Ticket money of the operator. A resold ticket exists twice (the seller's TRANSFERRED ticket and the buyer's new
         * one), but the operator is paid once: only the first sale counts, the resale price goes to the seller.
         * On a cancelled trip the last ticket counts, because its holder gets the refund, so nothing is left to settle.
         */
        @Query(value = """
            select coalesce(sum(p.paid_amount),0) from booking_passengers p join bus_trips t on t.id = p.trip_id
            join bus_bookings b on b.id = p.booking_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end
              and p.status in ('CONFIRMED','CANCELLED','TRANSFERRED')
              and ((t.status <> 'CANCELLED' and b.source <> 'RESALE') or (t.status = 'CANCELLED' and p.status <> 'TRANSFERRED'))
            """, nativeQuery = true)
        BigDecimal grossPaid(Long op, Instant start, Instant end);

        @Query(value = """
            select coalesce(sum(p.refund_amount),0) from booking_passengers p join bus_trips t on t.id = p.trip_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end
            """, nativeQuery = true)
        BigDecimal refunds(Long op, Instant start, Instant end);

        /** Birthday discounts RideBooking pays the operator for these trips (what is left after refunds). */
        @Query(value = """
            select coalesce(sum(p.birthday_topup),0) from booking_passengers p join bus_trips t on t.id = p.trip_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end
              and t.status <> 'CANCELLED' and p.status in ('CONFIRMED','CANCELLED','TRANSFERRED')
            """, nativeQuery = true)
        BigDecimal birthdayTopup(Long op, Instant start, Instant end);

        /** The part of grossPaid - refunds + birthdayTopup (same rules as above) from trips inside a launch-offer period. */
        @Query(value = """
            select coalesce(sum(
                case when p.status in ('CONFIRMED','CANCELLED','TRANSFERRED')
                      and ((t.status <> 'CANCELLED' and b.source <> 'RESALE') or (t.status = 'CANCELLED' and p.status <> 'TRANSFERRED'))
                     then coalesce(p.paid_amount,0) else 0 end
                - coalesce(p.refund_amount,0)
                + case when t.status <> 'CANCELLED' and p.status in ('CONFIRMED','CANCELLED','TRANSFERRED')
                     then coalesce(p.birthday_topup,0) else 0 end),0)
            from booking_passengers p join bus_trips t on t.id = p.trip_id join bus_bookings b on b.id = p.booking_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end
              and exists (select 1 from launch_offer_grants g
                  where ((g.kind = 'BUS' and g.subject_id = t.bus_id) or (g.kind = 'OPERATOR' and g.subject_id = t.operator_id))
                    and t.departure_at >= g.start_at and t.departure_at < g.end_at)
            """, nativeQuery = true)
        BigDecimal launchFree(Long op, Instant start, Instant end);

        /**
         * Buses x days for the monthly fee: every active bus (or a bus that ran in the period) from the day it was added
         * (and its operator approved), without the days inside a launch-offer period.
         */
        @Query(value = """
            select count(*) from (
                select cast(cast(:from as date) + n as timestamp) at time zone 'Asia/Kolkata' as day
                from generate_series(0, cast(:to as date) - cast(:from as date)) n) d
            join buses b on b.operator_id = :op and b.created_at < d.day + interval '1 day'
            join bus_operators o on o.id = b.operator_id and coalesce(o.approved_at, o.created_at) < d.day + interval '1 day'
            where (b.active or exists (select 1 from bus_trips t where t.bus_id = b.id and t.status <> 'CANCELLED'
                    and t.departure_at >= :start and t.departure_at < :end))
              and not exists (select 1 from launch_offer_grants g
                  where ((g.kind = 'BUS' and g.subject_id = b.id) or (g.kind = 'OPERATOR' and g.subject_id = b.operator_id))
                    and g.start_at < d.day + interval '1 day' and g.end_at > d.day)
            """, nativeQuery = true)
        long busFeeDays(Long op, java.time.LocalDate from, java.time.LocalDate to, Instant start, Instant end);

        @Query(value = """
            select count(distinct b.id) from bus_bookings b join bus_trips t on t.id = b.trip_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end
              and b.status in ('CONFIRMED','PARTIALLY_CANCELLED','CANCELLED') and b.confirmed_at is not null and b.source <> 'RESALE'
            """, nativeQuery = true)
        long bookings(Long op, Instant start, Instant end);

        /** Convenience fee report: [bookings, fee, gst] for bookings paid in the period (all operators). */
        @Query(value = """
            select count(*), coalesce(sum(b.convenience_fee),0), coalesce(sum(b.fee_gst_amount),0) from bus_bookings b
            where b.confirmed_at >= :start and b.confirmed_at < :end and b.convenience_fee > 0
            """, nativeQuery = true)
        List<Object[]> feeCollected(Instant start, Instant end);

        /** Convenience fee report: [fee + GST refunded, GST part of it] on bookings paid in the period. */
        @Query(value = """
            select coalesce(sum(p.fee_refund_amount),0),
                   coalesce(sum(case when p.fee_share + p.fee_gst_share > 0
                                     then round(p.fee_refund_amount * p.fee_gst_share / (p.fee_share + p.fee_gst_share), 2) else 0 end),0)
            from booking_passengers p join bus_bookings b on b.id = p.booking_id
            where b.confirmed_at >= :start and b.confirmed_at < :end and p.fee_refund_amount > 0
            """, nativeQuery = true)
        List<Object[]> feeRefunded(Instant start, Instant end);

        /** GST for the tax report: [fee split, ticket split, fee GST kept, ticket GST, ticket GST refunded] on bookings paid in the period. */
        @Query(value = """
            select b.fee_gst_split, b.ticket_gst_split,
                   coalesce(sum(p.fee_gst_share - case when p.fee_share + p.fee_gst_share > 0
                                     then round(p.fee_refund_amount * p.fee_gst_share / (p.fee_share + p.fee_gst_share), 2) else 0 end),0),
                   coalesce(sum(p.ticket_gst_share),0), coalesce(sum(p.ticket_gst_refund_amount),0)
            from booking_passengers p join bus_bookings b on b.id = p.booking_id
            where b.confirmed_at >= :start and b.confirmed_at < :end and (p.fee_gst_share > 0 or p.ticket_gst_share > 0)
            group by b.fee_gst_split, b.ticket_gst_split
            """, nativeQuery = true)
        List<Object[]> gstBySplit(Instant start, Instant end);

        @Query(value = """
            select count(*) from booking_passengers p join bus_trips t on t.id = p.trip_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end and p.status = 'CANCELLED'
            """, nativeQuery = true)
        long cancelledTickets(Long op, Instant start, Instant end);

        @Query(value = """
            select count(*) filter (where s.status = 'BOOKED'), count(*) from trip_seats s join bus_trips t on t.id = s.trip_id
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end and t.status <> 'CANCELLED'
            """, nativeQuery = true)
        List<Object[]> occupancy(Long op, Instant start, Instant end);

        @Query(value = """
            select count(*) filter (where t.delay_minutes <= 10), count(*) from bus_trips t
            where t.operator_id = :op and t.departure_at >= :start and t.departure_at < :end and t.status in ('DEPARTED','ARRIVED')
            """, nativeQuery = true)
        List<Object[]> onTime(Long op, Instant start, Instant end);

        @Query(value = """
            select r.id, fc.name, tc.name, count(distinct t.id),
                   count(p.id) filter (where p.status = 'CONFIRMED'),
                   coalesce(sum(p.paid_amount) filter (where p.status in ('CONFIRMED','TRANSFERRED','CANCELLED')
                       and ((t.status <> 'CANCELLED' and b.source <> 'RESALE') or (t.status = 'CANCELLED' and p.status <> 'TRANSFERRED'))),0)
            from bus_routes r join cities fc on fc.id = r.from_city_id join cities tc on tc.id = r.to_city_id
            left join bus_trips t on t.route_id = r.id and t.departure_at >= :start and t.departure_at < :end
            left join booking_passengers p on p.trip_id = t.id
            left join bus_bookings b on b.id = p.booking_id
            where r.operator_id = :op group by r.id, fc.name, tc.name order by 6 desc
            """, nativeQuery = true)
        List<Object[]> routePerformance(Long op, Instant start, Instant end);

        @Query(value = """
            select t.from_city_id, t.to_city_id, count(*) c from bus_bookings b join bus_trips t on t.id = b.trip_id
            where b.confirmed_at >= :since group by t.from_city_id, t.to_city_id order by c desc limit 10
            """, nativeQuery = true)
        List<Object[]> popularRoutes(Instant since);
    }

    public interface OperatorApiKeyRepository extends JpaRepository<OperatorApiKey, Long> {
        Optional<OperatorApiKey> findByKeyHash(String keyHash);
        List<OperatorApiKey> findByOperatorIdOrderByCreatedAtDesc(Long operatorId);
        long countByOperatorIdAndRevokedAtIsNull(Long operatorId);
    }

    /** Partner API: tickets on the operator's trips that were confirmed or cancelled on RideBooking since a time. */
    public interface PartnerFeedRepository extends JpaRepository<BookingPassenger, Long> {
        @Query("""
            select p from BookingPassenger p, BusBooking b where b.id = p.bookingId
              and p.tripId in (select t.id from BusTrip t where t.operatorId = :op)
              and ((p.status = 'CONFIRMED' and b.confirmedAt >= :since) or (p.cancelledAt is not null and p.cancelledAt >= :since))
            order by coalesce(p.cancelledAt, b.confirmedAt), p.id
            """)
        List<BookingPassenger> changedSince(Long op, Instant since, Pageable page);
    }

    public interface OutsideSeatSaleRepository extends JpaRepository<OutsideSeatSale, Long> {
        @Query("select o from OutsideSeatSale o where o.tripId = :tripId and o.seatNumber in :seats and o.releasedAt is null")
        List<OutsideSeatSale> open(Long tripId, Collection<String> seats);

        @Query("select count(o) from OutsideSeatSale o where o.operatorId = :op and o.releasedAt is null and o.departureAt >= :start and o.departureAt < :end and o.tripId in (select t.id from BusTrip t where t.status <> 'CANCELLED')")
        long chargeable(Long op, Instant start, Instant end);
    }
}
