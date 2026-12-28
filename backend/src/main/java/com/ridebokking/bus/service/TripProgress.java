package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusBooking;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.common.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;

/**
 * What customers see for a trip whose operator never pressed "Arrived". Only the shown status changes: the stored
 * trip and booking statuses stay as they are, because cancellation, refunds, settlements and on-time figures use them.
 */
final class TripProgress {
    static final String COMPLETED = "COMPLETED";
    /** A bus that still sends its position is still on the road, however late it is. */
    private static final Duration LIVE_GPS = Duration.ofMinutes(15);

    private final SettingsService settings;

    TripProgress(SettingsService settings) { this.settings = settings; }

    boolean finished(BusTrip t) {
        if (BusTrip.ARRIVED.equals(t.getStatus())) return true;
        if (BusTrip.CANCELLED.equals(t.getStatus())) return false;
        Instant now = Instant.now();
        if (t.getLocationUpdatedAt() != null && t.getLocationUpdatedAt().isAfter(now.minus(LIVE_GPS))) return false;
        long minutes = (long) t.getDelayMinutes() + settings.getInt("bus.trip.complete_after_minutes", 60);
        return t.getArrivalAt().plus(Duration.ofMinutes(minutes)).isBefore(now);
    }

    String tripStatus(BusTrip t) { return finished(t) ? BusTrip.ARRIVED : t.getStatus(); }

    String bookingStatus(BusBooking b, BusTrip t) {
        return b.isActiveTicketBooking() && finished(t) ? COMPLETED : b.getStatus();
    }
}
