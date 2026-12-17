package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operators that also sell seats on their own website or counter.
 * <ul>
 *   <li>Seat quota: a bus lists the seats sold on RideBooking; its other seats start every new trip blocked (QUOTA).</li>
 *   <li>Seats sold outside: a free seat can be blocked (OUTSIDE, with the operator's booking number) so RideBooking never sells it
 *       again, and released when the outside sale is cancelled.</li>
 * </ul>
 * Only free seats can be blocked and only operator-blocked seats can be released, so a RideBooking ticket is never touched.
 */
@Service
public class SeatQuotaService {

    private final BusRepository buses;
    private final LayoutSeatRepository layoutSeats;
    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final WaitlistService waitlist;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private OutsideSeatSaleRepository outsideSales;

    public SeatQuotaService(BusRepository buses, LayoutSeatRepository layoutSeats, TripRepository trips, TripSeatRepository seats,
                            WaitlistService waitlist, AuditService audit) {
        this.buses = buses;
        this.layoutSeats = layoutSeats;
        this.trips = trips;
        this.seats = seats;
        this.waitlist = waitlist;
        this.audit = audit;
    }

    /** null = every seat is sold on RideBooking. */
    public static Set<String> appSeatsOf(Bus b) {
        if (b.getAppSeats() == null || b.getAppSeats().isBlank()) return null;
        Set<String> out = new LinkedHashSet<>();
        for (String x : b.getAppSeats().split(",")) if (!x.isBlank()) out.add(x.trim().toUpperCase());
        return out;
    }

    /** Seats of a new trip that are not in the bus's quota start blocked for the operator. */
    public static void applyQuota(Bus bus, TripSeat s) {
        Set<String> app = appSeatsOf(bus);
        if (app != null && !app.contains(s.getSeatNumber().toUpperCase())) {
            s.setStatus(TripSeat.BLOCKED);
            s.setBlockedBy(TripSeat.BY_QUOTA);
        }
    }

    public record QuotaRequest(List<String> appSeats, Boolean applyToTrips) {}
    public record QuotaResult(Long busId, List<String> appSeats, int seatsTotal, int tripsUpdated, List<String> notChanged) {}

    @Transactional
    public QuotaResult setQuota(OperatorAccess.Ctx ctx, Long busId, QuotaRequest r) {
        Bus bus = buses.findById(busId).filter(x -> x.getOperatorId().equals(ctx.operatorId())).orElseThrow(() -> ApiException.notFound("Bus"));
        List<String> all = layoutSeats.findByLayoutIdOrderByDeckAscRowNoAscColNoAsc(bus.getLayoutId()).stream().map(ls -> ls.getSeatNumber().toUpperCase()).toList();
        Set<String> chosen = null;
        if (r.appSeats() != null) {
            chosen = new LinkedHashSet<>();
            for (String x : r.appSeats()) {
                String n = x == null ? "" : x.trim().toUpperCase();
                if (!all.contains(n)) throw ApiException.badRequest("INVALID_SEAT", "Seat " + x + " is not in this bus");
                chosen.add(n);
            }
            if (chosen.isEmpty()) throw ApiException.badRequest("VALIDATION_FAILED", "Choose at least one seat for RideBooking, or unpublish the trips instead");
            if (chosen.size() == all.size()) chosen = null; // every seat = no quota
        }
        bus.setAppSeats(chosen == null ? null : String.join(",", chosen));
        buses.save(bus);
        int updated = 0;
        Set<String> notChanged = new TreeSet<>();
        if (Boolean.TRUE.equals(r.applyToTrips())) {
            for (BusTrip t : trips.upcomingForBus(busId, Instant.now())) {
                boolean changed = false, freed = false;
                for (TripSeat s : seats.lockAll(t.getId())) {
                    boolean onApp = chosen == null || chosen.contains(s.getSeatNumber().toUpperCase());
                    if (onApp && TripSeat.BY_QUOTA.equals(s.getBlockedBy()) && TripSeat.BLOCKED.equals(s.getStatus())) {
                        s.release();
                        changed = freed = true;
                    } else if (!onApp && TripSeat.AVAILABLE.equals(s.getStatus())) {
                        s.setStatus(TripSeat.BLOCKED);
                        s.setBlockedBy(TripSeat.BY_QUOTA);
                        changed = true;
                    } else if (!onApp && (TripSeat.LOCKED.equals(s.getStatus()) || TripSeat.BOOKED.equals(s.getStatus()))) {
                        notChanged.add(s.getSeatNumber()); // a customer already holds or booked it: it stays theirs
                    }
                }
                if (changed) updated++;
                if (freed) waitlist.onSeatsReleased(t.getId());
            }
        }
        audit.record(ctx.userId(), "BUS_APP_SEATS_SET", "BUS", busId, null,
                (chosen == null ? "all seats" : chosen.size() + " of " + all.size() + " seats") + ", trips updated " + updated, null);
        return new QuotaResult(busId, chosen == null ? null : List.copyOf(chosen), all.size(), updated, List.copyOf(notChanged));
    }

    /** One seat as the operator (or its website) sees it. Status: AVAILABLE, ON_HOLD, BOOKED, KEPT, SOLD_OUTSIDE, UNAVAILABLE. */
    public record SeatRow(String seatNumber, String deck, int row, int col, String seatType, boolean ladiesOnly, String status, String outsideRef) {}

    public static String operatorStatus(TripSeat s) {
        return switch (s.getStatus()) {
            case TripSeat.AVAILABLE -> "AVAILABLE";
            case TripSeat.LOCKED -> s.getLockExpiresAt() == null || s.getLockExpiresAt().isBefore(Instant.now()) ? "AVAILABLE" : "ON_HOLD";
            case TripSeat.BOOKED -> "BOOKED";
            case TripSeat.BLOCKED -> TripSeat.BY_QUOTA.equals(s.getBlockedBy()) ? "KEPT" : TripSeat.BY_OUTSIDE.equals(s.getBlockedBy()) ? "SOLD_OUTSIDE" : "UNAVAILABLE";
            default -> s.getStatus();
        };
    }

    public BusTrip ownTrip(Long operatorId, Long tripId) {
        return trips.findById(tripId).filter(t -> t.getOperatorId().equals(operatorId)).orElseThrow(() -> ApiException.notFound("Trip"));
    }

    public List<SeatRow> seatRows(Long operatorId, Long tripId) {
        ownTrip(operatorId, tripId);
        return seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(tripId).stream()
                .map(s -> new SeatRow(s.getSeatNumber(), s.getDeck(), s.getRowNo(), s.getColNo(), s.getSeatType(), s.isLadiesOnly(), operatorStatus(s), s.getOutsideRef()))
                .toList();
    }

    public record HoldRequest(List<String> seats, String reason, String ref) {}
    public record SeatsRequest(List<String> seats) {}
    public record HoldResult(Long tripId, List<String> seats, String status) {}

    /** Blocks free seats for the operator: OUTSIDE (sold on its website/counter, with its booking number) or QUOTA (kept). All or nothing. */
    @Transactional
    public HoldResult hold(Long operatorId, Long tripId, HoldRequest r, Long actorId, String channel) {
        BusTrip t = ownTrip(operatorId, tripId);
        if (!BusTrip.SCHEDULED.equals(t.getStatus()) && !BusTrip.BOARDING.equals(t.getStatus()) && !BusTrip.DELAYED.equals(t.getStatus())) {
            throw ApiException.conflict("TRIP_CLOSED", "Seats of this trip can no longer be changed");
        }
        String reason = r.reason() == null || r.reason().isBlank() ? TripSeat.BY_OUTSIDE : r.reason().trim().toUpperCase();
        if (!reason.equals(TripSeat.BY_OUTSIDE) && !reason.equals(TripSeat.BY_QUOTA)) throw ApiException.badRequest("VALIDATION_FAILED", "Reason must be OUTSIDE or QUOTA");
        String ref = r.ref() == null || r.ref().isBlank() ? null : r.ref().trim();
        if (ref != null && ref.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Booking number is at most 60 characters");
        List<TripSeat> rows = lockChosen(tripId, r.seats());
        List<String> taken = new ArrayList<>();
        Instant now = Instant.now();
        for (TripSeat s : rows) {
            boolean expiredLock = TripSeat.LOCKED.equals(s.getStatus()) && s.getBookingId() == null && (s.getLockExpiresAt() == null || s.getLockExpiresAt().isBefore(now));
            if (!TripSeat.AVAILABLE.equals(s.getStatus()) && !expiredLock && !s.heldByOperator()) taken.add(s.getSeatNumber());
        }
        if (!taken.isEmpty()) throw ApiException.conflict("SEAT_NOT_FREE", "Already booked or on hold on RideBooking: " + String.join(", ", taken));
        Set<String> alreadyOutside = new HashSet<>();
        for (OutsideSeatSale o : outsideSales.open(tripId, rows.stream().map(TripSeat::getSeatNumber).toList())) {
            if (reason.equals(TripSeat.BY_OUTSIDE)) { alreadyOutside.add(o.getSeatNumber()); o.setOutsideRef(ref); }
            else o.setReleasedAt(now); // now kept, not sold outside
            outsideSales.save(o);
        }
        for (TripSeat s : rows) {
            s.release();
            s.setStatus(TripSeat.BLOCKED);
            s.setBlockedBy(reason);
            s.setOutsideRef(ref);
            if (reason.equals(TripSeat.BY_OUTSIDE) && !alreadyOutside.contains(s.getSeatNumber())) {
                OutsideSeatSale o = new OutsideSeatSale();
                o.setOperatorId(operatorId);
                o.setTripId(tripId);
                o.setSeatNumber(s.getSeatNumber());
                o.setOutsideRef(ref);
                o.setChannel(channel.length() > 30 ? channel.substring(0, 30) : channel);
                o.setDepartureAt(t.getDepartureAt());
                outsideSales.save(o);
            }
        }
        seats.saveAll(rows);
        List<String> nums = rows.stream().map(TripSeat::getSeatNumber).toList();
        audit.record(actorId, "BUS_SEATS_HELD", "BUS_TRIP", tripId, null, channel + " " + reason + " " + nums + (ref == null ? "" : " ref " + ref), null);
        return new HoldResult(tripId, nums, reason.equals(TripSeat.BY_QUOTA) ? "KEPT" : "SOLD_OUTSIDE");
    }

    /** Gives operator-blocked seats back to RideBooking. Seats booked on RideBooking or blocked by a cancelled trip are refused. */
    @Transactional
    public HoldResult release(Long operatorId, Long tripId, SeatsRequest r, Long actorId, String channel) {
        BusTrip t = ownTrip(operatorId, tripId);
        // Only before the bus leaves: a seat sold outside stays chargeable once the trip has departed.
        if (!BusTrip.SCHEDULED.equals(t.getStatus()) && !BusTrip.BOARDING.equals(t.getStatus()) && !BusTrip.DELAYED.equals(t.getStatus())
                || !t.getDepartureAt().isAfter(Instant.now())) {
            throw ApiException.conflict("TRIP_CLOSED", "Seats of this trip can no longer be changed");
        }
        List<TripSeat> rows = lockChosen(tripId, r.seats());
        List<String> bad = rows.stream().filter(s -> !s.heldByOperator()).map(TripSeat::getSeatNumber).toList();
        if (!bad.isEmpty()) throw ApiException.conflict("SEAT_NOT_HELD", "These seats are not kept or sold outside by you: " + String.join(", ", bad));
        rows.forEach(TripSeat::release);
        seats.saveAll(rows);
        Instant now = Instant.now();
        for (OutsideSeatSale o : outsideSales.open(tripId, rows.stream().map(TripSeat::getSeatNumber).toList())) {
            o.setReleasedAt(now); // sale cancelled before the trip: no fee
            outsideSales.save(o);
        }
        waitlist.onSeatsReleased(tripId);
        List<String> nums = rows.stream().map(TripSeat::getSeatNumber).toList();
        audit.record(actorId, "BUS_SEATS_RELEASED", "BUS_TRIP", tripId, null, channel + " " + nums, null);
        return new HoldResult(tripId, nums, "AVAILABLE");
    }

    private List<TripSeat> lockChosen(Long tripId, List<String> wanted) {
        if (wanted == null || wanted.isEmpty()) throw ApiException.badRequest("VALIDATION_FAILED", "Choose at least one seat");
        if (wanted.size() > 80) throw ApiException.badRequest("VALIDATION_FAILED", "At most 80 seats at a time");
        Set<String> names = new LinkedHashSet<>();
        for (String w : wanted) if (w != null && !w.isBlank()) names.add(w.trim());
        List<TripSeat> rows = seats.lockSeats(tripId, names);
        if (rows.size() != names.size()) {
            Set<String> found = new HashSet<>();
            rows.forEach(s -> found.add(s.getSeatNumber()));
            List<String> missing = names.stream().filter(n -> !found.contains(n)).toList();
            throw ApiException.badRequest("INVALID_SEAT", "No such seat on this trip: " + String.join(", ", missing));
        }
        return rows;
    }
}
