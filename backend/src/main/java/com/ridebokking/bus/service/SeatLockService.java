package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.PricingRule;
import com.ridebokking.bus.domain.TripSeat;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.bus.repo.BusRepositories.TripRepository;
import com.ridebokking.bus.repo.BusRepositories.TripSeatRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Temporary seat locking. The seat rows are locked in the database (SELECT ... FOR UPDATE) in
 * seat-number order while their status changes. So when two customers press "Book" for the same
 * seat at the same moment, the second one waits, then sees the seat is taken. Double booking is
 * impossible. Locks expire after "bus.seat_lock.minutes" and are released by a scheduler.
 */
@Service
public class SeatLockService {

    private final TripSeatRepository seats;
    private final TripRepository trips;
    private final PricingService pricing;
    private final PricingRuleRepository rules;
    private final SettingsService settings;
    private final WaitlistService waitlist;

    public SeatLockService(TripSeatRepository seats, TripRepository trips, PricingService pricing, PricingRuleRepository rules,
                           SettingsService settings, WaitlistService waitlist) {
        this.seats = seats;
        this.trips = trips;
        this.pricing = pricing;
        this.rules = rules;
        this.settings = settings;
        this.waitlist = waitlist;
    }

    public record LockedSeat(String seatNumber, String seatType, boolean ladiesOnly, BigDecimal price) {}
    public record LockResult(Long tripId, List<LockedSeat> seats, Instant lockExpiresAt, BigDecimal total) {}

    @Transactional
    public LockResult lock(Long userId, Long tripId, List<String> seatNumbers) {
        Set<String> wanted = new LinkedHashSet<>();
        if (seatNumbers != null) seatNumbers.forEach(s -> { if (s != null && !s.isBlank()) wanted.add(s.trim().toUpperCase()); });
        int max = settings.getInt("bus.max_seats_per_booking", 6);
        if (wanted.isEmpty()) throw ApiException.badRequest("NO_SEATS", "Please select at least one seat");
        if (wanted.size() > max) throw ApiException.badRequest("TOO_MANY_SEATS", "You can book at most " + max + " seats at a time");
        BusTrip trip = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!trip.isBookable()) throw ApiException.conflict("TRIP_NOT_BOOKABLE", "This trip can no longer be booked");

        List<TripSeat> rows = seats.lockSeats(tripId, wanted);
        if (rows.size() != wanted.size()) throw ApiException.badRequest("SEAT_NOT_FOUND", "One or more seats do not exist on this bus");
        for (TripSeat s : rows) {
            if (s.getBookingId() != null && s.lockActiveFor(userId)) {
                throw new ApiException(HttpStatus.CONFLICT, "UNPAID_BOOKING_EXISTS",
                        "You already have an unpaid booking for seat " + s.getSeatNumber() + ". Pay for it, or cancel it to choose seats again.",
                        Map.of("bookingId", String.valueOf(s.getBookingId())));
            }
            if (!s.isFreeFor(userId)) {
                throw ApiException.conflict("SEAT_NOT_AVAILABLE", "Seat " + s.getSeatNumber() + " was just taken by someone else. Please choose another seat.");
            }
        }
        // Release this user's other unpaid holds on the same trip (they changed their selection).
        for (TripSeat other : seats.findByTripIdAndStatusAndLockedByUserIdAndBookingIdIsNull(tripId, TripSeat.LOCKED, userId)) {
            if (!wanted.contains(other.getSeatNumber())) other.release();
        }
        Instant now = Instant.now();
        Instant expires = now.plus(Duration.ofMinutes(settings.getInt("bus.seat_lock.minutes", 10)));
        List<PricingRule> applicable = rules.applicable(trip.getOperatorId(), trip.getRouteId());
        BigDecimal total = BigDecimal.ZERO;
        List<LockedSeat> out = new java.util.ArrayList<>();
        for (TripSeat s : rows) {
            // Keep a price already frozen for this user (waitlist offer or re-lock), else freeze the current price.
            BigDecimal price = s.lockActiveFor(userId) && s.getLockedFare() != null ? s.getLockedFare() : pricing.seatPrice(trip, s.getSeatType(), now, applicable);
            Instant exp = s.lockActiveFor(userId) && s.getLockExpiresAt().isAfter(expires) ? s.getLockExpiresAt() : expires;
            s.setStatus(TripSeat.LOCKED);
            s.setLockedByUserId(userId);
            s.setLockExpiresAt(exp);
            s.setLockedFare(price);
            s.setBookingId(null);
            total = total.add(price);
            out.add(new LockedSeat(s.getSeatNumber(), s.getSeatType(), s.isLadiesOnly(), price));
        }
        seats.saveAll(rows);
        Instant earliest = rows.stream().map(TripSeat::getLockExpiresAt).min(Instant::compareTo).orElse(expires);
        return new LockResult(tripId, out, earliest, total);
    }

    /** Customer un-selects seats before paying. Seats tied to a pending booking are released with the booking. */
    @Transactional
    public void unlock(Long userId, Long tripId, List<String> seatNumbers) {
        List<TripSeat> rows = seats.lockSeats(tripId, seatNumbers.stream().map(s -> s.trim().toUpperCase()).toList());
        boolean any = false;
        for (TripSeat s : rows) {
            if (TripSeat.LOCKED.equals(s.getStatus()) && userId.equals(s.getLockedByUserId()) && s.getBookingId() == null) {
                s.release();
                any = true;
            }
        }
        if (any) waitlist.onSeatsReleased(tripId);
    }

    /** Scheduler: expired locks that are not part of a paid booking become AVAILABLE again. */
    @Transactional
    public int releaseExpired() {
        List<Long> ids = seats.expiredLockIds(Instant.now());
        if (ids.isEmpty()) return 0;
        Set<Long> tripsTouched = new java.util.HashSet<>();
        int n = 0;
        for (TripSeat s : seats.lockByIds(ids)) {
            if (TripSeat.LOCKED.equals(s.getStatus()) && s.getLockExpiresAt() != null && s.getLockExpiresAt().isBefore(Instant.now())) {
                s.release();
                tripsTouched.add(s.getTripId());
                n++;
            }
        }
        tripsTouched.forEach(waitlist::onSeatsReleased);
        return n;
    }
}
