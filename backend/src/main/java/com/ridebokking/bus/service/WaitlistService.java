package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.TripSeat;
import com.ridebokking.bus.domain.WaitlistEntry;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.bus.repo.BusRepositories.TripRepository;
import com.ridebokking.bus.repo.BusRepositories.TripSeatRepository;
import com.ridebokking.bus.repo.BusRepositories.WaitlistRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.notification.NotificationService;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Waitlist. When a bus is full, customers join a queue (higher priority first, then first come first served).
 * When seats become free, the next customer in the queue gets those seats held for them until the
 * acceptance deadline and is notified. They confirm by paying (normal booking). If they do not
 * pay in time, the offer expires and the seats go to the next customer.
 */
@Service
public class WaitlistService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM HH:mm").withZone(PricingService.IST);

    private final WaitlistRepository waitlist;
    private final TripSeatRepository seats;
    private final TripRepository trips;
    private final PricingService pricing;
    private final PricingRuleRepository rules;
    private final SettingsService settings;
    private final NotificationService notifications;

    public WaitlistService(WaitlistRepository waitlist, TripSeatRepository seats, TripRepository trips, PricingService pricing,
                           PricingRuleRepository rules, SettingsService settings, NotificationService notifications) {
        this.waitlist = waitlist;
        this.seats = seats;
        this.trips = trips;
        this.pricing = pricing;
        this.rules = rules;
        this.settings = settings;
        this.notifications = notifications;
    }

    @Transactional
    public WaitlistEntry join(Long userId, Long tripId, int seatsRequested) {
        if (!settings.getBool("bus.waitlist.enabled", true)) throw ApiException.badRequest("WAITLIST_DISABLED", "Waitlist is not available now");
        int max = settings.getInt("bus.max_seats_per_booking", 6);
        if (seatsRequested < 1 || seatsRequested > max) throw ApiException.badRequest("INVALID_SEAT_COUNT", "Seats must be between 1 and " + max);
        BusTrip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!t.isBookable()) throw ApiException.conflict("TRIP_NOT_BOOKABLE", "This trip can no longer be booked");
        if (waitlist.openFor(tripId, userId).isPresent()) throw ApiException.conflict("ALREADY_WAITLISTED", "You are already on the waitlist for this bus");
        if (seats.countFree(tripId, Instant.now()) >= seatsRequested) {
            throw ApiException.badRequest("SEATS_AVAILABLE", "Seats are available. Please book directly.");
        }
        WaitlistEntry e = new WaitlistEntry();
        e.setTripId(tripId);
        e.setUserId(userId);
        e.setSeatsRequested(seatsRequested);
        return waitlist.save(e);
    }

    @Transactional
    public WaitlistEntry cancel(Long userId, Long entryId) {
        WaitlistEntry e = waitlist.findById(entryId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Waitlist entry"));
        if (!WaitlistEntry.WAITING.equals(e.getStatus()) && !WaitlistEntry.OFFERED.equals(e.getStatus())) return e;
        boolean wasOffered = WaitlistEntry.OFFERED.equals(e.getStatus());
        e.setStatus(WaitlistEntry.CANCELLED);
        waitlist.save(e);
        if (wasOffered) releaseOfferedSeats(e);
        return e;
    }

    public List<WaitlistEntry> mine(Long userId) { return waitlist.findByUserIdOrderByCreatedAtDesc(userId); }

    /** Called (inside the caller's transaction) whenever seats of a trip become AVAILABLE. */
    @Transactional
    public void onSeatsReleased(Long tripId) {
        if (!settings.getBool("bus.waitlist.enabled", true)) return;
        BusTrip trip = trips.findById(tripId).orElse(null);
        if (trip == null || !trip.isBookable()) return;
        List<WaitlistEntry> queue = waitlist.waitingQueue(tripId);
        if (queue.isEmpty()) return;
        List<TripSeat> free = new ArrayList<>(seats.lockAvailable(tripId));
        Instant now = Instant.now();
        int acceptMinutes = settings.getInt("bus.waitlist.accept_minutes", 30);
        Instant deadline = now.plus(Duration.ofMinutes(acceptMinutes));
        if (deadline.isAfter(trip.getDepartureAt())) deadline = trip.getDepartureAt();
        var applicable = rules.applicable(trip.getOperatorId(), trip.getRouteId());
        for (WaitlistEntry e : queue) {
            if (free.size() < e.getSeatsRequested()) continue; // next customer may need fewer seats
            List<String> numbers = new ArrayList<>();
            for (int i = 0; i < e.getSeatsRequested(); i++) {
                TripSeat s = free.remove(0);
                s.setStatus(TripSeat.LOCKED);
                s.setLockedByUserId(e.getUserId());
                s.setLockExpiresAt(deadline);
                s.setLockedFare(pricing.seatPrice(trip, s.getSeatType(), now, applicable));
                s.setBookingId(null);
                seats.save(s);
                numbers.add(s.getSeatNumber());
            }
            e.setStatus(WaitlistEntry.OFFERED);
            e.setOfferedSeats(String.join(",", numbers));
            e.setOfferedAt(now);
            e.setOfferExpiresAt(deadline);
            waitlist.save(e);
            notifications.notify(e.getUserId(), "WAITLIST_OFFER", Map.of("deadline", TIME.format(deadline), "seats", String.join(",", numbers)),
                    "Seat available", "A seat is free on your waitlisted bus. Pay before " + TIME.format(deadline) + ".");
            if (free.isEmpty()) break;
        }
    }

    /** When the waitlisted customer completes a booking on that trip. */
    @Transactional
    public void markAccepted(Long tripId, Long userId, Long bookingId) {
        waitlist.openFor(tripId, userId).ifPresent(e -> {
            e.setStatus(WaitlistEntry.ACCEPTED);
            e.setBookingId(bookingId);
            waitlist.save(e);
        });
    }

    /** Scheduler: offers not paid before the deadline expire; seats go to the next customer. */
    @Transactional
    public int expireOffers() {
        int n = 0;
        for (WaitlistEntry e : waitlist.expiredOffers(Instant.now())) {
            e.setStatus(WaitlistEntry.EXPIRED);
            waitlist.save(e);
            releaseOfferedSeats(e);
            n++;
        }
        return n;
    }

    @Transactional
    public void cancelForTrip(Long tripId) {
        for (WaitlistEntry e : waitlist.findByTripIdAndStatusIn(tripId, List.of(WaitlistEntry.WAITING, WaitlistEntry.OFFERED))) {
            e.setStatus(WaitlistEntry.CANCELLED);
            waitlist.save(e);
            notifications.notify(e.getUserId(), "TRIP_UPDATE", Map.of("message", "The bus you were waitlisted for was cancelled by the operator."),
                    "Trip update", "The bus you were waitlisted for was cancelled by the operator.");
        }
    }

    private void releaseOfferedSeats(WaitlistEntry e) {
        if (e.getOfferedSeats() == null || e.getOfferedSeats().isBlank()) return;
        boolean any = false;
        for (TripSeat s : seats.lockSeats(e.getTripId(), List.of(e.getOfferedSeats().split(",")))) {
            if (TripSeat.LOCKED.equals(s.getStatus()) && e.getUserId().equals(s.getLockedByUserId()) && s.getBookingId() == null) {
                s.release();
                seats.save(s);
                any = true;
            }
        }
        if (any) onSeatsReleased(e.getTripId());
    }
}
