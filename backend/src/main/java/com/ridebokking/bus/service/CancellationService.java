package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.payment.PaymentService;
import com.ridebokking.payment.Refund;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cancellation and refunds.
 *  Customer: full or partial (some passengers). Refund % depends on hours left before departure
 *  (operator's own tiers, else platform tiers). Cancellation charge = paid - refund.
 *  Operator trip cancellation: every confirmed ticket is refunded 100%.
 *  Admin override: any % with a required reason.
 * A ticket that is listed for resale cannot be cancelled (and the other way round).
 */
@Service
public class CancellationService {

    private final BookingRepository bookings;
    private final PassengerRepository passengers;
    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final ResaleRepository resale;
    private final BookingRepository bookingRepo;
    private final InventoryService inventory;
    private final PaymentService payments;
    private final LoyaltyService loyalty;
    private final WaitlistService waitlist;
    private final NotificationService notifications;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private ConvenienceFees fees;
    @org.springframework.beans.factory.annotation.Autowired
    private BirthdayOffer birthday;

    public CancellationService(BookingRepository bookings, PassengerRepository passengers, TripRepository trips, TripSeatRepository seats,
                               ResaleRepository resale, InventoryService inventory, PaymentService payments, LoyaltyService loyalty,
                               WaitlistService waitlist, NotificationService notifications, AuditService audit) {
        this.bookings = bookings;
        this.bookingRepo = bookings;
        this.passengers = passengers;
        this.trips = trips;
        this.seats = seats;
        this.resale = resale;
        this.inventory = inventory;
        this.payments = payments;
        this.loyalty = loyalty;
        this.waitlist = waitlist;
        this.notifications = notifications;
        this.audit = audit;
    }

    /** paid/refund/charge include the convenience fee and all GST; fareRefund + ticketGstRefund + feeRefund = refund. */
    public record PassengerRefund(Long passengerId, String seatNumber, BigDecimal paid, int refundPercent, BigDecimal refund, BigDecimal charge,
                                  BigDecimal fareRefund, BigDecimal feeRefund, boolean feeRefunded, BigDecimal ticketGstRefund) {}
    public record CancelResult(String bookingRef, String bookingStatus, List<PassengerRefund> passengers, BigDecimal totalRefund,
                               String refundStatus, double hoursBeforeDeparture) {}

    public int refundPercent(BusTrip trip, Instant now) {
        double hours = Duration.between(now, trip.getDepartureAt()).toMinutes() / 60.0;
        for (CancellationRule r : inventory.tiers(trip.getOperatorId())) {
            if (hours >= r.getHoursBeforeMin()) return r.getRefundPercent();
        }
        return 0;
    }

    /** Shows what the customer would get back, without cancelling. */
    @Transactional(readOnly = true)
    public CancelResult preview(Long userId, Long bookingId, List<Long> passengerIds) {
        BusBooking b = bookings.findById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
        BusTrip trip = trips.findById(b.getTripId()).orElseThrow();
        List<BookingPassenger> chosen = choose(b, passengers.findByBookingIdOrderByIdAsc(b.getId()), passengerIds, userId);
        int pct = refundPercent(trip, Instant.now());
        boolean feeBack = feeRefundable(ConvenienceFees.CancelKind.CUSTOMER);
        List<PassengerRefund> lines = chosen.stream().map(p -> line(p, pct, feeBack)).toList();
        return new CancelResult(b.getBookingRef(), b.getStatus(), lines, lines.stream().map(PassengerRefund::refund).reduce(BigDecimal.ZERO, BigDecimal::add),
                "PREVIEW", hours(trip));
    }

    @Transactional
    public CancelResult customerCancel(Long userId, Long bookingId, List<Long> passengerIds, String reason) {
        BusBooking b = bookings.lockById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
        BusTrip trip = trips.findById(b.getTripId()).orElseThrow();
        if (!trip.getDepartureAt().isAfter(Instant.now()) || BusTrip.DEPARTED.equals(trip.getStatus()) || BusTrip.ARRIVED.equals(trip.getStatus())) {
            throw ApiException.conflict("TRIP_DEPARTED", "The bus has already left. This ticket cannot be cancelled.");
        }
        List<BookingPassenger> chosen = choose(b, passengers.lockByBooking(b.getId()), passengerIds, userId);
        int pct = refundPercent(trip, Instant.now());
        return cancel(b, trip, chosen, pct, "Customer cancellation" + (reason == null || reason.isBlank() ? "" : ": " + reason), userId, "CUSTOMER_CANCEL", ConvenienceFees.CancelKind.CUSTOMER);
    }

    @Transactional
    public CancelResult adminCancel(Long actorId, Long bookingId, List<Long> passengerIds, int refundPercent, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Reason is required for an admin override");
        if (refundPercent < 0 || refundPercent > 100) throw ApiException.badRequest("INVALID_PERCENT", "Refund must be 0-100%");
        BusBooking b = bookings.lockById(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        BusTrip trip = trips.findById(b.getTripId()).orElseThrow();
        List<BookingPassenger> chosen = choose(b, passengers.lockByBooking(b.getId()), passengerIds, null);
        return cancel(b, trip, chosen, refundPercent, "Admin override: " + reason, actorId, "ADMIN_CANCEL", ConvenienceFees.CancelKind.ADMIN);
    }

    /** Operator cancels a whole trip: every confirmed ticket gets a 100% refund, nobody is left silently. */
    @Transactional
    public Map<String, Object> operatorCancelTrip(OperatorAccess.Ctx ctx, Long tripId, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for cancelling the trip");
        BusTrip trip = trips.lockById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        OperatorAccess.sameOperator(ctx, trip.getOperatorId());
        return cancelTrip(trip, reason, ctx.userId());
    }

    @Transactional
    public Map<String, Object> adminCancelTrip(Long actorId, Long tripId, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Reason is required");
        BusTrip trip = trips.lockById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        return cancelTrip(trip, reason, actorId);
    }

    private Map<String, Object> cancelTrip(BusTrip trip, String reason, Long actorId) {
        if (BusTrip.CANCELLED.equals(trip.getStatus())) throw ApiException.conflict("ALREADY_CANCELLED", "Trip is already cancelled");
        if (BusTrip.ARRIVED.equals(trip.getStatus())) throw ApiException.conflict("TRIP_FINISHED", "This trip is already finished");
        String old = trip.getStatus();
        trip.setStatus(BusTrip.CANCELLED);
        trip.setCancelReason(reason);
        trips.save(trip);
        // Open resale listings end; the seller keeps the ticket, which is now refunded in full.
        for (ResaleListing l : resale.findByTripIdAndStatusIn(trip.getId(), List.of(ResaleListing.ACTIVE, ResaleListing.LOCKED))) {
            l.setStatus(ResaleListing.CANCELLED);
            resale.save(l);
        }
        int tickets = 0;
        BigDecimal refunded = BigDecimal.ZERO;
        for (BusBooking b0 : bookings.findByTripId(trip.getId())) {
            BusBooking b = bookings.lockById(b0.getId()).orElseThrow();
            if (!b.isActiveTicketBooking()) continue;
            List<BookingPassenger> pax = passengers.lockByBooking(b.getId()).stream()
                    .filter(p -> BookingPassenger.CONFIRMED.equals(p.getStatus())).toList();
            if (pax.isEmpty()) continue;
            CancelResult r = cancel(b, trip, pax, 100, "Trip cancelled by operator: " + reason, actorId, "TRIP_CANCEL", ConvenienceFees.CancelKind.TRIP);
            tickets += r.passengers().size();
            refunded = refunded.add(r.totalRefund());
        }
        waitlist.cancelForTrip(trip.getId());
        audit.record(actorId, "BUS_TRIP_CANCELLED", "BUS_TRIP", trip.getId(), old, BusTrip.CANCELLED, reason);
        return Map.of("tripId", trip.getId(), "ticketsRefunded", tickets, "totalRefund", refunded);
    }

    private List<BookingPassenger> choose(BusBooking b, List<BookingPassenger> all, List<Long> ids, Long holderUserId) {
        if (!b.isActiveTicketBooking()) throw ApiException.conflict("NOT_CANCELLABLE", "This booking is " + b.getStatus().toLowerCase().replace('_', ' '));
        List<BookingPassenger> chosen = all.stream()
                .filter(p -> BookingPassenger.CONFIRMED.equals(p.getStatus()))
                .filter(p -> holderUserId == null || holderUserId.equals(p.getHolderUserId()))
                .filter(p -> ids == null || ids.isEmpty() || ids.contains(p.getId())).toList();
        if (chosen.isEmpty()) throw ApiException.badRequest("NOTHING_TO_CANCEL", "No cancellable tickets selected");
        if (ids != null && !ids.isEmpty() && chosen.size() != ids.size()) {
            throw ApiException.badRequest("NOT_CANCELLABLE", "Some selected tickets cannot be cancelled");
        }
        for (BookingPassenger p : chosen) {
            if (p.getBoardedAt() != null) throw ApiException.conflict("ALREADY_BOARDED", "Seat " + p.getSeatNumber() + " has already boarded");
            if (resale.openForPassenger(p.getId()).isPresent()) {
                throw ApiException.conflict("LISTED_FOR_RESALE", "Seat " + p.getSeatNumber() + " is listed for resale. Remove the listing first.");
            }
        }
        return chosen;
    }

    private boolean feeRefundable(ConvenienceFees.CancelKind kind) { return fees == null || fees.refundable(kind); }

    /** Fare part and the GST on it refunded at pct; the convenience fee + its GST at the same pct only when the Admin's refund rule allows it. */
    static PassengerRefund line(BookingPassenger p, int pct, boolean feeBack) {
        BigDecimal hundred = BigDecimal.valueOf(100);
        BigDecimal fareRefund = p.getPaidAmount().multiply(BigDecimal.valueOf(pct)).divide(hundred, 2, RoundingMode.DOWN);
        BigDecimal feePaid = nz(p.getFeeShare()).add(nz(p.getFeeGstShare()));
        BigDecimal feeRefund = feeBack ? feePaid.multiply(BigDecimal.valueOf(pct)).divide(hundred, 2, RoundingMode.DOWN) : BigDecimal.ZERO.setScale(2);
        BigDecimal ticketGst = nz(p.getTicketGstShare());
        BigDecimal ticketGstRefund = ticketGst.multiply(BigDecimal.valueOf(pct)).divide(hundred, 2, RoundingMode.DOWN);
        BigDecimal paid = p.getPaidAmount().add(ticketGst).add(feePaid);
        BigDecimal refund = fareRefund.add(ticketGstRefund).add(feeRefund);
        return new PassengerRefund(p.getId(), p.getSeatNumber(), paid, pct, refund, paid.subtract(refund), fareRefund, feeRefund,
                feeBack && feePaid.signum() > 0, ticketGstRefund);
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private CancelResult cancel(BusBooking b, BusTrip trip, List<BookingPassenger> chosen, int pct, String reason, Long actorId, String action,
                                ConvenienceFees.CancelKind kind) {
        boolean feeBack = feeRefundable(kind);
        Instant now = Instant.now();
        List<PassengerRefund> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        List<TripSeat> rows = seats.lockByIds(chosen.stream().map(BookingPassenger::getTripSeatId).toList());
        Map<Long, TripSeat> seatById = new HashMap<>();
        rows.forEach(s -> seatById.put(s.getId(), s));
        for (BookingPassenger p : chosen) {
            PassengerRefund l = line(p, pct, feeBack);
            lines.add(l);
            total = total.add(l.refund());
            p.setStatus(BookingPassenger.CANCELLED);
            p.setQrValid(false);
            p.setRefundAmount(l.fareRefund());
            p.setFeeRefundAmount(l.feeRefund());
            p.setTicketGstRefundAmount(l.ticketGstRefund());
            p.setBirthdayTopup(BirthdayOffer.topupAfterRefund(p, pct));
            p.setCancelledAt(now);
            TripSeat s = seatById.get(p.getTripSeatId());
            if (s != null && !BusTrip.CANCELLED.equals(trip.getStatus())) s.release();
            else if (s != null) { s.setStatus(TripSeat.BLOCKED); s.setBookingId(null); }
        }
        passengers.saveAll(chosen);
        seats.saveAll(rows);

        String refundStatus = "NONE";
        if (total.signum() > 0) {
            Refund r = payments.refund(paymentIdFor(b), total, reason + " (" + b.getBookingRef() + ")", actorId);
            refundStatus = r.getStatus();
        }
        b.setRefundedAmount(b.getRefundedAmount().add(total));
        boolean anyLeft = passengers.findByBookingIdOrderByIdAsc(b.getId()).stream().anyMatch(p -> BookingPassenger.CONFIRMED.equals(p.getStatus()));
        b.setStatus(anyLeft ? BusBooking.PARTIALLY_CANCELLED : BusBooking.CANCELLED);
        if (!anyLeft) {
            b.setCancelledAt(now);
            birthday.onFullyCancelled(b, kind);
            // Points earned on a fully cancelled booking are taken back; points used (and points cleared by using them) are returned.
            loyalty.takeBack(b.getUserId(), loyalty.pointsFor(b.getTotalAmount()) + b.getCashbackPoints(), "cancel:" + b.getId());
            int back = b.getLoyaltyPointsUsed() + loyalty.clearedBy(b.getUserId(), "booking:" + b.getId());
            if (back > 0) loyalty.earn(b.getUserId(), back, "REVERSAL", "cancel-return:" + b.getId());
        }
        bookings.save(b);
        audit.record(actorId, action, "BUS_BOOKING", b.getId(), null,
                "seats=" + chosen.stream().map(BookingPassenger::getSeatNumber).toList() + " refund%=" + pct + " refund=" + total, reason);
        Set<Long> owners = new HashSet<>();
        chosen.forEach(p -> owners.add(p.getHolderUserId()));
        String rs = refundStatus;
        BigDecimal tot = total;
        owners.forEach(u -> notifications.notify(u, "BOOKING_CANCELLED", Map.of("bookingRef", b.getBookingRef(), "refund", tot, "refundStatus", rs),
                "Booking cancelled", "Booking " + b.getBookingRef() + " is cancelled. Refund Rs " + tot + "."));
        if (!BusTrip.CANCELLED.equals(trip.getStatus())) waitlist.onSeatsReleased(trip.getId());
        return new CancelResult(b.getBookingRef(), b.getStatus(), lines, total, refundStatus, hours(trip));
    }

    private Long paymentIdFor(BusBooking b) {
        if (b.getPaymentId() == null) throw ApiException.conflict("NO_PAYMENT", "No payment found for this booking");
        return b.getPaymentId();
    }

    private static double hours(BusTrip trip) {
        return Math.round(Duration.between(Instant.now(), trip.getDepartureAt()).toMinutes() / 6.0) / 10.0;
    }
}
