package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.notification.NotificationService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Boarding, trip status, delays, GPS location, live tracking, boarding reminders and ratings. */
@Service
public class TripOpsService {

    private static final Set<String> STATUSES = Set.of(BusTrip.BOARDING, BusTrip.DEPARTED, BusTrip.ARRIVED, BusTrip.DELAYED, BusTrip.SCHEDULED);

    private final TripRepository trips;
    private final PassengerRepository passengers;
    private final BookingRepository bookings;
    private final BoardingScanRepository scans;
    private final BusRepository buses;
    private final StopRepository stops;
    private final OperatorRepository operators;
    private final RatingRepository ratings;
    private final SettingsService settings;
    private final TripProgress progress;
    private final NotificationService notifications;
    private final AuditService audit;
    private final com.ridebokking.realtime.RealtimePublisher realtime;

    public TripOpsService(TripRepository trips, PassengerRepository passengers, BookingRepository bookings, BoardingScanRepository scans,
                          BusRepository buses, StopRepository stops, OperatorRepository operators, RatingRepository ratings,
                          SettingsService settings, NotificationService notifications, AuditService audit, com.ridebokking.realtime.RealtimePublisher realtime) {
        this.realtime = realtime;
        this.trips = trips;
        this.passengers = passengers;
        this.bookings = bookings;
        this.scans = scans;
        this.buses = buses;
        this.stops = stops;
        this.operators = operators;
        this.ratings = ratings;
        this.settings = settings;
        this.progress = new TripProgress(settings);
        this.notifications = notifications;
        this.audit = audit;
    }

    /**
     * seats is filled only for a booking QR (all seats of one booking): one row per seat with its own result.
     * For a booking QR, seatNumber/passengerName list the seats boarded by this scan.
     */
    public record ScanResult(String result, String message, String seatNumber, String passengerName, String gender, String assistance,
                             String ticketNo, Instant boardedAt, String bookingRef, List<SeatScan> seats) {}

    public record SeatScan(String seatNumber, String passengerName, int age, String gender, String assistance, String ticketNo,
                           String result, String message, Instant boardedAt) {}

    /**
     * Boarding staff scans the QR. The passenger row is locked, so the same QR scanned twice (even at
     * the same moment on two phones) boards only once; the second scan returns DUPLICATE.
     */
    @Transactional
    public ScanResult scan(OperatorAccess.Ctx ctx, Long tripId, String qrData) {
        return scan(ctx, tripId, qrData, null, false);
    }

    /**
     * Booking QR options: preview=true only lists the seats (result PREVIEW, nothing boarded, nothing logged) so the
     * staff can choose; onlySeats boards just those seat numbers (the others stay NOT_SELECTED and can board on a later
     * scan). Without them every valid seat boards at once. A seat ticket QR ignores both.
     */
    @Transactional
    public ScanResult scan(OperatorAccess.Ctx ctx, Long tripId, String qrData, List<String> onlySeats, boolean preview) {
        TicketQr.Scanned sc = TicketQr.parse(qrData);
        String token = sc.token();
        java.util.Set<String> chosen = onlySeats == null ? java.util.Set.of()
                : onlySeats.stream().filter(Objects::nonNull).map(String::strip).filter(x -> !x.isEmpty()).collect(java.util.stream.Collectors.toSet());
        if (sc.kind() == TicketQr.Kind.BOOKING) return scanBooking(ctx, tripId, token, chosen, preview);
        BookingPassenger p = token == null ? null : passengers.findByQrToken(token).orElse(null);
        // A booking token typed without its "RBB:" prefix
        if (p == null && token != null && !token.isBlank() && bookings.findByTicketToken(token).isPresent()) return scanBooking(ctx, tripId, token, chosen, preview);
        if (p == null) return record(null, tripId, ctx.userId(), "INVALID", "This QR code is not a RideBooking ticket", null);
        p = passengers.lockByIds(List.of(p.getId())).get(0);
        BusTrip trip = trips.findById(p.getTripId()).orElseThrow();
        if (!trip.getOperatorId().equals(ctx.operatorId())) return record(null, tripId, ctx.userId(), "INVALID", "This ticket is not for your bus", null);
        if (tripId != null && !tripId.equals(p.getTripId())) return record(p, tripId, ctx.userId(), "WRONG_TRIP", "This ticket is for another trip", p);
        if (!p.isQrValid() || !BookingPassenger.CONFIRMED.equals(p.getStatus())) {
            String why = BookingPassenger.TRANSFERRED.equals(p.getStatus()) ? "This ticket was resold; the old QR is no longer valid"
                    : "This ticket is " + p.getStatus().toLowerCase();
            return record(p, p.getTripId(), ctx.userId(), "INVALID", why, p);
        }
        if (BusTrip.CANCELLED.equals(trip.getStatus())) return record(p, p.getTripId(), ctx.userId(), "INVALID", "This trip is cancelled", p);
        if (p.getBoardedAt() != null) return record(p, p.getTripId(), ctx.userId(), "DUPLICATE", "Already boarded at " + p.getBoardedAt(), p);
        p.setBoardedAt(Instant.now());
        p.setBoardedBy(ctx.userId());
        passengers.save(p);
        return record(p, p.getTripId(), ctx.userId(), "BOARDED", "Boarded. Seat " + p.getSeatNumber(), p);
    }

    /**
     * Booking QR: boards every valid, not yet boarded seat of the booking at once. Seats are locked, so two scans at
     * the same moment board each seat only once. Cancelled or resold seats are listed but not boarded.
     */
    private ScanResult scanBooking(OperatorAccess.Ctx ctx, Long tripId, String token, java.util.Set<String> chosen, boolean preview) {
        BusBooking b = token == null || token.isBlank() ? null : bookings.findByTicketToken(token).orElse(null);
        if (b == null) return record(null, tripId, ctx.userId(), "INVALID", "This QR code is not a RideBooking ticket", null);
        BusTrip trip = trips.findById(b.getTripId()).orElseThrow();
        if (!trip.getOperatorId().equals(ctx.operatorId())) return record(null, tripId, ctx.userId(), "INVALID", "This ticket is not for your bus", null);
        List<BookingPassenger> pax = passengers.lockByBooking(b.getId()).stream()
                .filter(p -> !BookingPassenger.PENDING.equals(p.getStatus()) && p.getTicketNo() != null).toList();
        if (pax.isEmpty()) return record(null, b.getTripId(), ctx.userId(), "INVALID", "This booking has no tickets", null);
        String overall;
        String msg;
        List<SeatScan> rows = new ArrayList<>();
        if (!chosen.isEmpty()) {
            java.util.Set<String> known = pax.stream().map(BookingPassenger::getSeatNumber).collect(java.util.stream.Collectors.toSet());
            List<String> unknown = chosen.stream().filter(x -> !known.contains(x)).sorted().toList();
            if (!unknown.isEmpty()) throw ApiException.badRequest("SEAT_NOT_IN_BOOKING", "Seat " + String.join(", ", unknown) + " is not in this booking");
        }
        if (tripId != null && !tripId.equals(b.getTripId())) {
            overall = "WRONG_TRIP";
            msg = "This booking is for another trip";
            for (BookingPassenger p : pax) { rows.add(seatRow(p, "WRONG_TRIP", msg)); if (!preview) saveScan(p.getId(), tripId, ctx.userId(), "WRONG_TRIP"); }
        } else if (BusTrip.CANCELLED.equals(trip.getStatus())) {
            overall = "INVALID";
            msg = "This trip is cancelled";
            for (BookingPassenger p : pax) { rows.add(seatRow(p, "INVALID", msg)); if (!preview) saveScan(p.getId(), b.getTripId(), ctx.userId(), "INVALID"); }
        } else {
            Instant now = Instant.now();
            int boarded = 0, already = 0, invalid = 0, ready = 0, skipped = 0;
            for (BookingPassenger p : pax) {
                String r;
                String m;
                if (!p.isQrValid() || !BookingPassenger.CONFIRMED.equals(p.getStatus())) {
                    r = "INVALID";
                    m = BookingPassenger.TRANSFERRED.equals(p.getStatus()) ? "Resold; not valid on this booking" : "Ticket " + p.getStatus().toLowerCase();
                    invalid++;
                } else if (p.getBoardedAt() != null) {
                    r = "DUPLICATE";
                    m = "Already boarded";
                    already++;
                } else if (preview) {
                    r = "READY";
                    m = "Can board";
                    ready++;
                } else if (!chosen.isEmpty() && !chosen.contains(p.getSeatNumber())) {
                    r = "NOT_SELECTED";
                    m = "Not boarded now (can board later)";
                    skipped++;
                } else {
                    p.setBoardedAt(now);
                    p.setBoardedBy(ctx.userId());
                    passengers.save(p);
                    r = "BOARDED";
                    m = "Boarded";
                    boarded++;
                }
                rows.add(seatRow(p, r, m));
                if (!preview && !"NOT_SELECTED".equals(r)) saveScan(p.getId(), b.getTripId(), ctx.userId(), r);
            }
            if (preview) {
                overall = "PREVIEW";
                msg = ready > 0 ? ready + (ready == 1 ? " seat can" : " seats can") + " board. Choose who is boarding now."
                        + (already > 0 ? " (" + already + " already boarded)" : "")
                        : already > 0 ? "All valid seats of this booking are already boarded" : "No valid tickets in this booking";
            } else if (boarded > 0) {
                overall = "BOARDED";
                msg = "Boarded " + boarded + (boarded == 1 ? " seat" : " seats") + ": "
                        + rows.stream().filter(x -> "BOARDED".equals(x.result())).map(SeatScan::seatNumber).collect(java.util.stream.Collectors.joining(", "))
                        + (already > 0 ? " (" + already + " already boarded)" : "") + (invalid > 0 ? " (" + invalid + " not valid)" : "")
                        + (skipped > 0 ? " (" + skipped + " not boarded now)" : "");
            } else if (!chosen.isEmpty() && skipped > 0) {
                overall = "DUPLICATE";
                msg = "The chosen seats are already boarded or not valid";
            } else if (already > 0) {
                overall = "DUPLICATE";
                msg = "All valid seats of this booking are already boarded";
            } else {
                overall = "INVALID";
                msg = "No valid tickets in this booking";
            }
        }
        List<SeatScan> shown = rows.stream().filter(x -> "BOARDED".equals(x.result())).toList();
        if (shown.isEmpty()) shown = rows;
        String seatsText = shown.stream().map(SeatScan::seatNumber).collect(java.util.stream.Collectors.joining(", "));
        String names = shown.stream().map(SeatScan::passengerName).collect(java.util.stream.Collectors.joining(", "));
        String assistance = rows.stream().map(SeatScan::assistance).filter(a -> a != null && !a.isBlank()).distinct().collect(java.util.stream.Collectors.joining(", "));
        Instant at = rows.stream().map(SeatScan::boardedAt).filter(Objects::nonNull).max(Instant::compareTo).orElse(null);
        return new ScanResult(overall, msg, seatsText, names, null, assistance.isEmpty() ? null : assistance, null, at, b.getBookingRef(), rows);
    }

    private static SeatScan seatRow(BookingPassenger p, String result, String message) {
        return new SeatScan(p.getSeatNumber(), p.getName(), p.getAge(), p.getGender(), p.getAssistance(), p.getTicketNo(), result, message, p.getBoardedAt());
    }

    private void saveScan(Long passengerId, Long tripId, Long by, String result) {
        BoardingScan s = new BoardingScan();
        s.setPassengerId(passengerId);
        s.setTripId(tripId);
        s.setScannedBy(by);
        s.setResult(result);
        scans.save(s);
    }

    private ScanResult record(BookingPassenger p, Long tripId, Long by, String result, String msg, BookingPassenger shown) {
        BoardingScan s = new BoardingScan();
        s.setPassengerId(p == null ? null : p.getId());
        s.setTripId(tripId);
        s.setScannedBy(by);
        s.setResult(result);
        scans.save(s);
        return shown == null ? new ScanResult(result, msg, null, null, null, null, null, null, null, null)
                : new ScanResult(result, msg, shown.getSeatNumber(), shown.getName(), shown.getGender(), shown.getAssistance(), shown.getTicketNo(),
                        shown.getBoardedAt(), null, null);
    }

    public record PassengerRow(Long passengerId, String bookingRef, String seatNumber, String name, int age, String gender,
                               String assistance, boolean lowerBerthPref, String ticketNo, Instant boardedAt, String contactPhone,
                               String boardingPoint) {}

    /** Passenger list for a trip (operator staff). Includes assistance needs for senior/disabled passengers. */
    public List<PassengerRow> passengerList(OperatorAccess.Ctx ctx, Long tripId) {
        BusTrip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        OperatorAccess.sameOperator(ctx, t.getOperatorId());
        Map<Long, BusBooking> bk = new HashMap<>();
        return passengers.findByTripIdAndStatusOrderBySeatNumberAsc(tripId, BookingPassenger.CONFIRMED).stream().map(p -> {
            BusBooking b = bk.computeIfAbsent(p.getBookingId(), id -> bookings.findById(id).orElseThrow());
            String bp = b.getBoardingStopId() == null ? null : stops.findById(b.getBoardingStopId()).map(RouteStop::getName).orElse(null);
            return new PassengerRow(p.getId(), b.getBookingRef(), p.getSeatNumber(), p.getName(), p.getAge(), p.getGender(), p.getAssistance(),
                    p.isLowerBerthPref(), p.getTicketNo(), p.getBoardedAt(), b.getContactPhone(), bp);
        }).toList();
    }

    public record StatusRequest(String status, Integer delayMinutes, String message) {}

    @Transactional
    public BusTrip updateStatus(OperatorAccess.Ctx ctx, Long tripId, StatusRequest r) {
        BusTrip t = trips.lockById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        OperatorAccess.sameOperator(ctx, t.getOperatorId());
        if (r.status() == null || !STATUSES.contains(r.status())) throw ApiException.badRequest("INVALID_STATUS", "Status must be SCHEDULED, BOARDING, DELAYED, DEPARTED or ARRIVED");
        if (BusTrip.CANCELLED.equals(t.getStatus()) || BusTrip.ARRIVED.equals(t.getStatus())) {
            throw ApiException.conflict("TRIP_CLOSED", "This trip is " + t.getStatus().toLowerCase());
        }
        String old = t.getStatus() + "/" + t.getDelayMinutes();
        t.setStatus(r.status());
        if (r.delayMinutes() != null) {
            if (r.delayMinutes() < 0 || r.delayMinutes() > 24 * 60) throw ApiException.badRequest("INVALID_DELAY", "Delay must be 0-1440 minutes");
            t.setDelayMinutes(r.delayMinutes());
        }
        t.setStatusMessage(r.message());
        trips.save(t);
        audit.record(ctx.userId(), "BUS_TRIP_STATUS", "BUS_TRIP", tripId, old, t.getStatus() + "/" + t.getDelayMinutes(), r.message());
        String msg = switch (t.getStatus()) {
            case BusTrip.DELAYED -> "Your bus is delayed by about " + t.getDelayMinutes() + " minutes." + (r.message() == null ? "" : " " + r.message());
            case BusTrip.BOARDING -> "Boarding has started for your bus.";
            case BusTrip.DEPARTED -> "Your bus has departed.";
            case BusTrip.ARRIVED -> "Your bus has arrived. Thank you for travelling with us. Please rate your trip.";
            default -> null;
        };
        if (msg != null) notifyTravellers(tripId, msg);
        return t;
    }

    private void notifyTravellers(Long tripId, String msg) {
        Set<Long> users = new HashSet<>();
        passengers.findByTripIdAndStatusOrderBySeatNumberAsc(tripId, BookingPassenger.CONFIRMED).forEach(p -> users.add(p.getHolderUserId()));
        users.forEach(u -> notifications.notify(u, "TRIP_UPDATE", Map.of("message", msg), "Trip update", msg));
    }

    @Transactional
    public BusTrip updateLocation(OperatorAccess.Ctx ctx, Long tripId, double lat, double lng) {
        if (lat < -90 || lat > 90 || lng < -180 || lng > 180) throw ApiException.badRequest("INVALID_LOCATION", "Invalid coordinates");
        BusTrip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        OperatorAccess.sameOperator(ctx, t.getOperatorId());
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        if (!bus.isGpsEnabled()) throw ApiException.badRequest("GPS_NOT_ENABLED", "GPS tracking is not enabled for this bus");
        t.setCurrentLat(lat);
        t.setCurrentLng(lng);
        t.setLocationUpdatedAt(Instant.now());
        BusTrip saved = trips.save(t);
        // Live position for ticket holders' tracking screens (/topic/bus-trip/{id}/location).
        realtime.publishToTopic("bus-trip/" + tripId + "/location",
                Map.of("tripId", tripId, "lat", lat, "lng", lng, "at", saved.getLocationUpdatedAt().toString()));
        return saved;
    }

    public record Tracking(Long tripId, String status, int delayMinutes, String statusMessage, Instant departureAt, Instant expectedArrival,
                           boolean gpsAvailable, Double lat, Double lng, Instant locationUpdatedAt) {}

    /** For the ticket holder. Location is shown only if the bus has GPS and the last update is recent (15 min). */
    public Tracking tracking(Long userId, Long bookingId) {
        BusBooking b = bookings.findById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        boolean holder = b.getUserId().equals(userId) || passengers.findByBookingIdOrderByIdAsc(b.getId()).stream().anyMatch(p -> p.getHolderUserId().equals(userId));
        if (!holder) throw ApiException.notFound("Booking");
        BusTrip t = trips.findById(b.getTripId()).orElseThrow();
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        boolean fresh = t.getLocationUpdatedAt() != null && t.getLocationUpdatedAt().isAfter(Instant.now().minus(Duration.ofMinutes(15)));
        boolean gps = bus.isGpsEnabled() && fresh && !BusTrip.ARRIVED.equals(t.getStatus());
        return new Tracking(t.getId(), progress.tripStatus(t), t.getDelayMinutes(), t.getStatusMessage(), t.getDepartureAt(),
                t.getArrivalAt().plus(Duration.ofMinutes(t.getDelayMinutes())), gps, gps ? t.getCurrentLat() : null, gps ? t.getCurrentLng() : null,
                gps ? t.getLocationUpdatedAt() : null);
    }

    /** Scheduler: boarding reminders before departure. */
    @Transactional
    public int sendReminders() {
        int minutes = settings.getInt("bus.reminder.minutes_before", 60);
        Instant now = Instant.now();
        int n = 0;
        for (BusTrip t : trips.needingReminder(now, now.plus(Duration.ofMinutes(minutes)))) {
            Set<Long> notified = new HashSet<>();
            for (BookingPassenger p : passengers.findByTripIdAndStatusOrderBySeatNumberAsc(t.getId(), BookingPassenger.CONFIRMED)) {
                if (!notified.add(p.getHolderUserId())) continue; // one reminder per ticket holder
                BusBooking b = bookings.findById(p.getBookingId()).orElseThrow();
                String bp = b.getBoardingStopId() == null ? "" : stops.findById(b.getBoardingStopId()).map(RouteStop::getName).orElse("");
                notifications.notify(p.getHolderUserId(), "BOARDING_REMINDER", Map.of("bookingRef", b.getBookingRef(),
                                "departure", BookingService.DT.format(t.getDepartureAt()), "boardingPoint", bp),
                        "Boarding reminder", "Your bus " + b.getBookingRef() + " leaves at " + BookingService.DT.format(t.getDepartureAt()));
                n++;
            }
            t.setReminderSent(true);
            trips.save(t);
        }
        return n;
    }

    /** Rating after the trip: only the booking owner, only once, only when the trip has arrived and someone travelled. */
    @Transactional
    public BusRating rate(Long userId, Long bookingId, int rating, String comment) {
        if (rating < 1 || rating > 5) throw ApiException.badRequest("INVALID_RATING", "Rating must be 1 to 5");
        BusBooking b = bookings.findById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
        BusTrip t = trips.findById(b.getTripId()).orElseThrow();
        boolean completed = progress.finished(t) || (BusTrip.DEPARTED.equals(t.getStatus()) && t.getArrivalAt().isBefore(Instant.now()));
        boolean travelled = passengers.findByBookingIdOrderByIdAsc(b.getId()).stream().anyMatch(p -> BookingPassenger.CONFIRMED.equals(p.getStatus()));
        if (!completed || !travelled) throw ApiException.conflict("NOT_RATEABLE", "You can rate only after a completed trip");
        if (ratings.existsByBookingId(bookingId)) throw ApiException.conflict("ALREADY_RATED", "You have already rated this trip");
        BusRating r = new BusRating();
        r.setBookingId(bookingId);
        r.setUserId(userId);
        r.setOperatorId(t.getOperatorId());
        r.setTripId(t.getId());
        r.setRating(rating);
        r.setComment(comment == null ? null : comment.length() > 500 ? comment.substring(0, 500) : comment);
        ratings.save(r);
        Object[] st = ratings.stats(t.getOperatorId()).get(0);
        BusOperator op = operators.findById(t.getOperatorId()).orElseThrow();
        op.setRatingAvg(BigDecimal.valueOf(((Number) st[0]).doubleValue()).setScale(2, RoundingMode.HALF_UP));
        op.setRatingCount(((Number) st[1]).intValue());
        operators.save(op);
        return r;
    }
}
