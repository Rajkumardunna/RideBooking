package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.bus.service.InventoryService;
import com.ridebokking.bus.service.PartnerKeyService;
import com.ridebokking.bus.service.SeatQuotaService;
import com.ridebokking.common.ApiException;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Partner API for bus operators that also sell on their own website or booking software (server to server).
 * Auth: header X-Api-Key (created in the operator portal, page "Website & API"). Every call sees only the key's operator.
 * Their system: reads trips and seats, blocks a seat the moment it sells it ("hold"), gives it back when that sale is
 * cancelled ("release"), and reads tickets sold on RideBooking ("tickets?since=") to block them on its side.
 */
@RestController
@RequestMapping("/api/partner/v1")
public class PartnerApiController {

    private final PartnerKeyService keys;
    private final SeatQuotaService quota;
    private final InventoryService inventory;
    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final BusRepository buses;
    private final PartnerFeedRepository feed;
    private final BookingRepository bookings;
    private final CityRepository cities;

    public PartnerApiController(PartnerKeyService keys, SeatQuotaService quota, InventoryService inventory, TripRepository trips,
                                TripSeatRepository seats, BusRepository buses, PartnerFeedRepository feed, BookingRepository bookings,
                                CityRepository cities) {
        this.keys = keys;
        this.quota = quota;
        this.inventory = inventory;
        this.trips = trips;
        this.seats = seats;
        this.buses = buses;
        this.feed = feed;
        this.bookings = bookings;
        this.cities = cities;
    }

    private PartnerKeyService.Partner partner(String key) { return keys.authenticate(key); }

    public record PartnerTrip(Long tripId, String externalRef, String fromCity, String toCity, Instant departureAt, Instant arrivalAt,
                              String status, boolean published, String busNumber, String busName, int seatsTotal, int availableOnRideBooking,
                              int bookedOnRideBooking, int keptByYou, int soldOutside) {}

    @GetMapping("/trips")
    @Transactional(readOnly = true)
    public List<PartnerTrip> trips(@RequestHeader(value = "X-Api-Key", required = false) String key,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Long op = partner(key).operatorId();
        if (from != null && to != null && ChronoUnit.DAYS.between(from, to) > 62) throw ApiException.badRequest("VALIDATION_FAILED", "Ask for at most 62 days at a time");
        Map<Long, String> cityNames = new HashMap<>();
        return inventory.operatorTrips(op, from, to).stream().map(t -> view(t, cityNames)).toList();
    }

    @GetMapping("/trips/{tripId}")
    @Transactional(readOnly = true)
    public PartnerTrip trip(@RequestHeader(value = "X-Api-Key", required = false) String key, @PathVariable Long tripId) {
        return view(quota.ownTrip(partner(key).operatorId(), tripId), new HashMap<>());
    }

    public record ExternalRefRequest(String externalRef) {}

    /** Save your own trip id on our trip, so both systems can match trips. */
    @PutMapping("/trips/{tripId}/external-ref")
    @Transactional
    public PartnerTrip externalRef(@RequestHeader(value = "X-Api-Key", required = false) String key, @PathVariable Long tripId,
                                   @RequestBody ExternalRefRequest r) {
        BusTrip t = quota.ownTrip(partner(key).operatorId(), tripId);
        String ref = r.externalRef() == null || r.externalRef().isBlank() ? null : r.externalRef().trim();
        if (ref != null && ref.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "externalRef is at most 60 characters");
        t.setExternalRef(ref);
        trips.save(t);
        return view(t, new HashMap<>());
    }

    @GetMapping("/trips/{tripId}/seats")
    public List<SeatQuotaService.SeatRow> seats(@RequestHeader(value = "X-Api-Key", required = false) String key, @PathVariable Long tripId) {
        return quota.seatRows(partner(key).operatorId(), tripId);
    }

    /** You sold these seats on your side: RideBooking stops selling them. All or nothing; 409 SEAT_NOT_FREE if one is taken here. */
    @PostMapping("/trips/{tripId}/hold")
    public SeatQuotaService.HoldResult hold(@RequestHeader(value = "X-Api-Key", required = false) String key, @PathVariable Long tripId,
                                            @RequestBody SeatQuotaService.HoldRequest r) {
        PartnerKeyService.Partner p = partner(key);
        return quota.hold(p.operatorId(), tripId, new SeatQuotaService.HoldRequest(r.seats(), r.reason() == null ? TripSeat.BY_OUTSIDE : r.reason(), r.ref()),
                null, "API key #" + p.keyId());
    }

    /** Your sale was cancelled: RideBooking may sell these seats again. */
    @PostMapping("/trips/{tripId}/release")
    public SeatQuotaService.HoldResult release(@RequestHeader(value = "X-Api-Key", required = false) String key, @PathVariable Long tripId,
                                               @RequestBody SeatQuotaService.SeatsRequest r) {
        PartnerKeyService.Partner p = partner(key);
        return quota.release(p.operatorId(), tripId, r, null, "API key #" + p.keyId());
    }

    public record PartnerTicket(Long id, Long tripId, String tripExternalRef, String seatNumber, String bookingRef, String ticketNo,
                                String passengerName, int age, String gender, String status, Instant confirmedAt, Instant cancelledAt) {}
    public record TicketFeed(List<PartnerTicket> tickets, Instant nextSince, boolean more) {}

    /** Tickets on your trips confirmed or cancelled on RideBooking since a time (ISO-8601). Call again with nextSince. */
    @GetMapping("/tickets")
    @Transactional(readOnly = true)
    public TicketFeed tickets(@RequestHeader(value = "X-Api-Key", required = false) String key,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since) {
        Long op = partner(key).operatorId();
        int limit = 200;
        List<BookingPassenger> rows = feed.changedSince(op, since, PageRequest.of(0, limit + 1));
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        Map<Long, BusTrip> tripCache = new HashMap<>();
        Map<Long, BusBooking> bookingCache = new HashMap<>();
        Instant next = since;
        List<PartnerTicket> out = new ArrayList<>();
        for (BookingPassenger p : rows) {
            BusTrip t = tripCache.computeIfAbsent(p.getTripId(), id -> trips.findById(id).orElseThrow());
            BusBooking b = bookingCache.computeIfAbsent(p.getBookingId(), id -> bookings.findById(id).orElseThrow());
            Instant changed = p.getCancelledAt() != null ? p.getCancelledAt() : b.getConfirmedAt();
            if (changed != null && changed.isAfter(next)) next = changed;
            out.add(new PartnerTicket(p.getId(), t.getId(), t.getExternalRef(), p.getSeatNumber(), b.getBookingRef(), p.getTicketNo(), p.getName(),
                    p.getAge(), p.getGender(), p.getStatus(), b.getConfirmedAt(), p.getCancelledAt()));
        }
        // nextSince is the last change time seen (inclusive): the next call may repeat a ticket, so match tickets by id and status.
        return new TicketFeed(out, next, more);
    }

    private PartnerTrip view(BusTrip t, Map<Long, String> cityNames) {
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        int total = 0, avail = 0, booked = 0, kept = 0, outside = 0;
        for (TripSeat s : seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(t.getId())) {
            total++;
            switch (SeatQuotaService.operatorStatus(s)) {
                case "AVAILABLE" -> avail++;
                case "BOOKED", "ON_HOLD" -> booked++;
                case "KEPT" -> kept++;
                case "SOLD_OUTSIDE" -> outside++;
                default -> { }
            }
        }
        return new PartnerTrip(t.getId(), t.getExternalRef(), city(t.getFromCityId(), cityNames), city(t.getToCityId(), cityNames), t.getDepartureAt(),
                t.getArrivalAt(), t.getStatus(), t.isPublished(), bus.getRegistrationNumber(), bus.getName(), total, avail, booked, kept, outside);
    }

    private String city(Long id, Map<Long, String> cache) {
        return cache.computeIfAbsent(id, x -> cities.findById(x).map(City::getName).orElse("?"));
    }
}
