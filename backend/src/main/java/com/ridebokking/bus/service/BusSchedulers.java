package com.ridebokking.bus.service;

import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background jobs of BookTheBus. Each job calls a @Transactional service method (own transaction),
 * and one failing job never stops the others.
 */
@Component
public class BusSchedulers {

    private static final Logger log = LoggerFactory.getLogger(BusSchedulers.class);

    private final SeatLockService seatLocks;
    private final BookingService bookings;
    private final WaitlistService waitlist;
    private final ResaleService resale;
    private final TripOpsService tripOps;
    private final LoyaltyService loyalty;

    public BusSchedulers(SeatLockService seatLocks, BookingService bookings, WaitlistService waitlist, ResaleService resale,
                         TripOpsService tripOps, LoyaltyService loyalty) {
        this.seatLocks = seatLocks;
        this.bookings = bookings;
        this.waitlist = waitlist;
        this.resale = resale;
        this.tripOps = tripOps;
        this.loyalty = loyalty;
    }

    /** Releases seat holds that ran out of time (and offers them to the waitlist). */
    @Scheduled(fixedDelay = 30_000, initialDelay = 45_000)
    public void seatLocks() { run("seat-lock expiry", seatLocks::releaseExpired); }

    /** Unpaid bookings past their hold time become EXPIRED. */
    @Scheduled(fixedDelay = 30_000, initialDelay = 50_000)
    public void pendingBookings() { run("booking expiry", bookings::expirePending); }

    /** Waitlist offers not accepted in time move to the next person. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 55_000)
    public void waitlistOffers() { run("waitlist offer expiry", waitlist::expireOffers); }

    /** Resale listings close at departure. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void resaleListings() { run("resale expiry", resale::expireAtDeparture); }

    /** Boarding reminders before departure. */
    @Scheduled(fixedDelay = 120_000, initialDelay = 65_000)
    public void reminders() { run("boarding reminders", tripOps::sendReminders); }

    /** Old loyalty points expire. */
    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Kolkata")
    public void loyaltyExpiry() { run("loyalty expiry", loyalty::expirePoints); }

    private void run(String name, IntSupplier job) {
        try {
            int n = job.getAsInt();
            if (n > 0) log.info("BookTheBus job '{}' handled {} item(s)", name, n);
        } catch (RuntimeException e) {
            log.warn("BookTheBus job '{}' failed: {}", name, e.getMessage());
        }
    }
}
