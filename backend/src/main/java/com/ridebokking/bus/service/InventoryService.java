package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operator inventory: seat layouts, buses, routes with stops, scheduled trips, refund tiers. */
@Service
public class InventoryService {

    private static final Set<String> SEAT_TYPES = Set.of("SEATER", "SLEEPER", "SEMI_SLEEPER");
    private static final Set<String> POSITIONS = Set.of("WINDOW", "AISLE", "MIDDLE");

    private final LayoutRepository layouts;
    private final LayoutSeatRepository layoutSeats;
    private final BusRepository buses;
    private final RouteRepository routes;
    private final StopRepository stops;
    private final TripRepository trips;
    private final TripSeatRepository tripSeats;
    private final CancellationRuleRepository cancelRules;
    private final CityRepository cities;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers launchOffers;

    public InventoryService(LayoutRepository layouts, LayoutSeatRepository layoutSeats, BusRepository buses, RouteRepository routes,
                            StopRepository stops, TripRepository trips, TripSeatRepository tripSeats,
                            CancellationRuleRepository cancelRules, CityRepository cities, AuditService audit) {
        this.layouts = layouts;
        this.layoutSeats = layoutSeats;
        this.buses = buses;
        this.routes = routes;
        this.stops = stops;
        this.trips = trips;
        this.tripSeats = tripSeats;
        this.cancelRules = cancelRules;
        this.cities = cities;
        this.audit = audit;
    }

    // ---------- Layouts ----------

    public record SeatSpec(String seatNumber, String deck, int row, int col, String seatType, String position, boolean ladiesOnly) {}
    public record LayoutRequest(String name, List<SeatSpec> seats) {}
    public record LayoutView(SeatLayout layout, List<LayoutSeat> seats) {}

    @Transactional
    public LayoutView createLayout(Long operatorId, LayoutRequest r, Long actorId) {
        if (r.name() == null || r.name().isBlank() || r.seats() == null || r.seats().isEmpty()) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Layout name and at least one seat are required");
        }
        if (r.seats().size() > 80) throw ApiException.badRequest("TOO_MANY_SEATS", "A layout can have at most 80 seats");
        Set<String> numbers = new HashSet<>();
        Set<String> cells = new HashSet<>();
        for (SeatSpec s : r.seats()) {
            if (s.seatNumber() == null || s.seatNumber().isBlank() || s.seatNumber().length() > 8) throw ApiException.badRequest("INVALID_SEAT", "Seat number is required (max 8 characters)");
            if (!numbers.add(s.seatNumber().trim().toUpperCase())) throw ApiException.badRequest("DUPLICATE_SEAT", "Seat " + s.seatNumber() + " is repeated");
            String deck = s.deck() == null ? "LOWER" : s.deck();
            if (!deck.equals("LOWER") && !deck.equals("UPPER")) throw ApiException.badRequest("INVALID_SEAT", "Deck must be LOWER or UPPER");
            if (!cells.add(deck + s.row() + ":" + s.col())) throw ApiException.badRequest("INVALID_SEAT", "Two seats are in the same place");
            if (!SEAT_TYPES.contains(s.seatType())) throw ApiException.badRequest("INVALID_SEAT", "Seat type must be SEATER, SLEEPER or SEMI_SLEEPER");
            if (!POSITIONS.contains(s.position())) throw ApiException.badRequest("INVALID_SEAT", "Position must be WINDOW, AISLE or MIDDLE");
        }
        SeatLayout l = new SeatLayout();
        l.setOperatorId(operatorId);
        l.setName(r.name().trim());
        layouts.save(l);
        List<LayoutSeat> saved = new ArrayList<>();
        for (SeatSpec s : r.seats()) {
            LayoutSeat ls = new LayoutSeat();
            ls.setLayoutId(l.getId());
            ls.setSeatNumber(s.seatNumber().trim().toUpperCase());
            ls.setDeck(s.deck() == null ? "LOWER" : s.deck());
            ls.setRowNo(s.row());
            ls.setColNo(s.col());
            ls.setSeatType(s.seatType());
            ls.setPosition(s.position());
            ls.setLadiesOnly(s.ladiesOnly());
            saved.add(layoutSeats.save(ls));
        }
        audit.record(actorId, "SEAT_LAYOUT_CREATED", "SEAT_LAYOUT", l.getId(), null, l.getName() + " seats=" + saved.size(), null);
        return new LayoutView(l, saved);
    }

    public List<LayoutView> layouts(Long operatorId) {
        return layouts.findByOperatorIdOrderByIdAsc(operatorId).stream()
                .map(l -> new LayoutView(l, layoutSeats.findByLayoutIdOrderByDeckAscRowNoAscColNoAsc(l.getId()))).toList();
    }

    // ---------- Buses ----------

    public record BusRequest(String registrationNumber, String name, Boolean ac, String seatType, Long layoutId,
                             List<String> amenities, Boolean gpsEnabled, Boolean active) {}

    @Transactional
    public Bus saveBus(Long operatorId, Long busId, BusRequest r, Long actorId) {
        Bus b = busId == null ? new Bus() : buses.findById(busId).filter(x -> x.getOperatorId().equals(operatorId))
                .orElseThrow(() -> ApiException.notFound("Bus"));
        if (busId == null) {
            if (r.registrationNumber() == null || r.registrationNumber().isBlank()) throw ApiException.badRequest("VALIDATION_FAILED", "Registration number is required");
            if (buses.findByRegistrationNumberIgnoreCase(r.registrationNumber().trim()).isPresent()) {
                throw ApiException.conflict("BUS_EXISTS", "A bus with this registration number already exists");
            }
            b.setRegistrationNumber(r.registrationNumber().trim().toUpperCase());
            b.setOperatorId(operatorId);
        }
        if (r.name() != null) b.setName(r.name().trim());
        if (r.ac() != null) b.setAc(r.ac());
        if (r.seatType() != null) {
            if (!SEAT_TYPES.contains(r.seatType())) throw ApiException.badRequest("INVALID_SEAT_TYPE", "Seat type must be SEATER, SLEEPER or SEMI_SLEEPER");
            b.setSeatType(r.seatType());
        }
        if (r.layoutId() != null) {
            layouts.findById(r.layoutId()).filter(l -> l.getOperatorId().equals(operatorId)).orElseThrow(() -> ApiException.notFound("Seat layout"));
            if (b.getLayoutId() != null && !b.getLayoutId().equals(r.layoutId())) b.setAppSeats(null); // new layout: seat quota starts again (all seats)
            b.setLayoutId(r.layoutId());
        }
        if (r.gpsEnabled() != null) b.setGpsEnabled(r.gpsEnabled());
        if (r.active() != null) b.setActive(r.active());
        if (r.amenities() != null) {
            List<String> clean = new ArrayList<>();
            for (String a : r.amenities()) {
                String x = a.trim().toUpperCase();
                if (!Bus.AMENITIES.contains(x)) throw ApiException.badRequest("INVALID_AMENITY", "Unknown amenity " + a);
                if (!clean.contains(x)) clean.add(x);
            }
            b.setAmenities(String.join(",", clean));
        }
        // Only show what the bus really has: AC amenity needs an AC bus, GPS amenity needs GPS.
        List<String> am = new ArrayList<>(b.amenityList());
        if (!b.isAc()) am.remove("AC");
        if (b.isGpsEnabled() && !am.contains("GPS")) am.add("GPS");
        if (!b.isGpsEnabled()) am.remove("GPS");
        b.setAmenities(String.join(",", am));
        if (b.getName() == null || b.getSeatType() == null || b.getLayoutId() == null) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Bus name, seat type and seat layout are required");
        }
        buses.save(b);
        if (busId == null) launchOffers.onBusAdded(b);
        audit.record(actorId, busId == null ? "BUS_CREATED" : "BUS_UPDATED", "BUS", b.getId(), null, b.getRegistrationNumber() + " active=" + b.isActive(), null);
        return b;
    }

    public List<Bus> buses(Long operatorId) { return buses.findByOperatorIdOrderByIdAsc(operatorId); }

    // ---------- Routes ----------

    public record StopSpec(Long cityId, String name, String address, Double latitude, Double longitude, String stopType, int minutesFromStart) {}
    public record RouteRequest(Long fromCityId, Long toCityId, int distanceKm, int durationMinutes, List<StopSpec> stops) {}
    public record RouteView(BusRoute route, List<RouteStop> stops) {}

    @Transactional
    public RouteView createRoute(Long operatorId, RouteRequest r, Long actorId) {
        if (r.fromCityId() == null || r.toCityId() == null || r.fromCityId().equals(r.toCityId())) {
            throw ApiException.badRequest("VALIDATION_FAILED", "From and To cities are required and must be different");
        }
        cities.findById(r.fromCityId()).orElseThrow(() -> ApiException.notFound("From city"));
        cities.findById(r.toCityId()).orElseThrow(() -> ApiException.notFound("To city"));
        if (r.durationMinutes() <= 0 || r.distanceKm() <= 0) throw ApiException.badRequest("VALIDATION_FAILED", "Distance and duration must be more than zero");
        if (r.stops() == null || r.stops().stream().noneMatch(s -> "BOARDING".equals(s.stopType())) || r.stops().stream().noneMatch(s -> "DROPPING".equals(s.stopType()))) {
            throw ApiException.badRequest("STOPS_REQUIRED", "A route needs at least one boarding point and one dropping point");
        }
        BusRoute route = new BusRoute();
        route.setOperatorId(operatorId);
        route.setFromCityId(r.fromCityId());
        route.setToCityId(r.toCityId());
        route.setDistanceKm(r.distanceKm());
        route.setDurationMinutes(r.durationMinutes());
        routes.save(route);
        List<RouteStop> saved = new ArrayList<>();
        for (StopSpec s : r.stops()) {
            if (!"BOARDING".equals(s.stopType()) && !"DROPPING".equals(s.stopType())) throw ApiException.badRequest("VALIDATION_FAILED", "Stop type must be BOARDING or DROPPING");
            if ((s.latitude() != null || s.longitude() != null) && !com.ridebokking.common.GeoUtils.inIndia(s.latitude(), s.longitude())) {
                throw ApiException.badRequest("INVALID_LOCATION", "Location of stop " + s.name() + " is not in India. Please check latitude and longitude, or leave them empty.");
            }
            RouteStop st = new RouteStop();
            st.setRouteId(route.getId());
            st.setCityId(s.cityId() == null ? ("BOARDING".equals(s.stopType()) ? r.fromCityId() : r.toCityId()) : s.cityId());
            st.setName(s.name());
            st.setAddress(s.address());
            st.setLatitude(s.latitude());
            st.setLongitude(s.longitude());
            st.setStopType(s.stopType());
            st.setMinutesFromStart(s.minutesFromStart());
            saved.add(stops.save(st));
        }
        audit.record(actorId, "BUS_ROUTE_CREATED", "BUS_ROUTE", route.getId(), null, r.fromCityId() + "->" + r.toCityId(), null);
        return new RouteView(route, saved);
    }

    public List<RouteView> routes(Long operatorId) {
        return routes.findByOperatorIdOrderByIdAsc(operatorId).stream()
                .map(rt -> new RouteView(rt, stops.findByRouteIdOrderByMinutesFromStartAsc(rt.getId()))).toList();
    }

    // ---------- Trips ----------

    public record TripRequest(Long routeId, Long busId, Instant departureAt, BigDecimal baseFare) {}
    public record BulkTripRequest(Long routeId, Long busId, LocalDate fromDate, LocalDate toDate, LocalTime departureTime,
                                  List<DayOfWeek> daysOfWeek, BigDecimal baseFare) {}

    @Transactional
    public BusTrip createTrip(OperatorAccess.Ctx ctx, TripRequest r) {
        requireApproved(ctx);
        return createTripInternal(ctx.operatorId(), r.routeId(), r.busId(), r.departureAt(), r.baseFare(), ctx.userId());
    }

    @Transactional
    public List<BusTrip> createTrips(OperatorAccess.Ctx ctx, BulkTripRequest r) {
        requireApproved(ctx);
        if (r.fromDate() == null || r.toDate() == null || r.departureTime() == null || r.toDate().isBefore(r.fromDate())) {
            throw ApiException.badRequest("VALIDATION_FAILED", "fromDate, toDate and departureTime are required");
        }
        if (r.fromDate().plusDays(92).isBefore(r.toDate())) throw ApiException.badRequest("RANGE_TOO_LONG", "At most 92 days at a time");
        List<BusTrip> out = new ArrayList<>();
        for (LocalDate d = r.fromDate(); !d.isAfter(r.toDate()); d = d.plusDays(1)) {
            if (r.daysOfWeek() != null && !r.daysOfWeek().isEmpty() && !r.daysOfWeek().contains(d.getDayOfWeek())) continue;
            Instant dep = d.atTime(r.departureTime()).atZone(PricingService.IST).toInstant();
            if (dep.isBefore(Instant.now())) continue;
            out.add(createTripInternal(ctx.operatorId(), r.routeId(), r.busId(), dep, r.baseFare(), ctx.userId()));
        }
        return out;
    }

    /** Also used by the testing seeder. Creates the trip and one trip_seat row per layout seat. */
    @Transactional
    public BusTrip createTripInternal(Long operatorId, Long routeId, Long busId, Instant departureAt, BigDecimal baseFare, Long actorId) {
        if (routeId == null || busId == null) throw ApiException.badRequest("VALIDATION_FAILED", "Choose a route and a bus");
        BusRoute route = routes.findById(routeId).filter(x -> x.getOperatorId().equals(operatorId)).orElseThrow(() -> ApiException.notFound("Route"));
        Bus bus = buses.findById(busId).filter(x -> x.getOperatorId().equals(operatorId)).orElseThrow(() -> ApiException.notFound("Bus"));
        if (!bus.isActive()) throw ApiException.badRequest("BUS_INACTIVE", "This bus is not active");
        if (!route.isActive()) throw ApiException.badRequest("ROUTE_INACTIVE", "This route is turned off");
        if (departureAt == null || departureAt.isBefore(Instant.now())) throw ApiException.badRequest("INVALID_DEPARTURE", "Departure must be in the future");
        if (baseFare == null || baseFare.signum() <= 0) throw ApiException.badRequest("INVALID_FARE", "Base fare must be more than zero");
        Instant arrival = departureAt.plus(Duration.ofMinutes(route.getDurationMinutes()));
        if (trips.busBusy(busId, departureAt, arrival)) {
            throw ApiException.conflict("BUS_ALREADY_SCHEDULED", "This bus already has a trip at that time");
        }
        BusTrip t = new BusTrip();
        t.setRouteId(routeId);
        t.setBusId(busId);
        t.setOperatorId(operatorId);
        t.setFromCityId(route.getFromCityId());
        t.setToCityId(route.getToCityId());
        t.setDepartureAt(departureAt);
        t.setArrivalAt(arrival);
        t.setBaseFare(baseFare.setScale(2, java.math.RoundingMode.HALF_UP));
        trips.save(t);
        for (LayoutSeat ls : layoutSeats.findByLayoutIdOrderByDeckAscRowNoAscColNoAsc(bus.getLayoutId())) {
            TripSeat s = new TripSeat();
            s.setTripId(t.getId());
            s.setSeatNumber(ls.getSeatNumber());
            s.setDeck(ls.getDeck());
            s.setRowNo(ls.getRowNo());
            s.setColNo(ls.getColNo());
            s.setSeatType(ls.getSeatType());
            s.setPosition(ls.getPosition());
            s.setLadiesOnly(ls.isLadiesOnly());
            SeatQuotaService.applyQuota(bus, s); // seats the operator keeps for its own website/counter
            tripSeats.save(s);
        }
        return t;
    }

    /**
     * Turns a route on or off. Turning it off only stops NEW trips on it; trips that are already
     * scheduled (and their confirmed bookings) are never cancelled silently.
     */
    @Transactional
    public BusRoute setRouteActive(OperatorAccess.Ctx ctx, Long routeId, boolean active, String reason) {
        BusRoute route = routes.findById(routeId).filter(x -> x.getOperatorId().equals(ctx.operatorId()))
                .orElseThrow(() -> ApiException.notFound("Route"));
        if (route.isActive() == active) return route;
        route.setActive(active);
        routes.save(route);
        audit.record(ctx.userId(), active ? "BUS_ROUTE_ACTIVATED" : "BUS_ROUTE_DEACTIVATED", "BUS_ROUTE", routeId, !active, active, reason);
        return route;
    }

    public record PublishRequest(Boolean published, String reason) {}

    /** Show or hide a trip in customer search. Hiding does not cancel it: seats already booked stay booked. */
    @org.springframework.transaction.annotation.Transactional
    public BusTrip setPublished(OperatorAccess.Ctx ctx, Long tripId, PublishRequest r) {
        if (r == null || r.published() == null) throw ApiException.badRequest("VALIDATION_FAILED", "Say whether the trip is published");
        BusTrip t = trips.findById(tripId).filter(x -> x.getOperatorId().equals(ctx.operatorId()))
                .orElseThrow(() -> ApiException.notFound("Trip"));
        if (BusTrip.CANCELLED.equals(t.getStatus())) throw ApiException.badRequest("TRIP_NOT_EDITABLE", "Cancelled trips cannot be published");
        boolean old = t.isPublished();
        t.setPublished(r.published());
        trips.save(t);
        audit.record(ctx.userId(), r.published() ? "BUS_TRIP_PUBLISHED" : "BUS_TRIP_UNPUBLISHED", "BUS_TRIP", tripId,
                String.valueOf(old), String.valueOf(r.published()), r.reason());
        return t;
    }

    public record TripUpdateRequest(Instant departureAt, BigDecimal baseFare, String reason) {}

    /**
     * Edits a scheduled trip. The fare can change at any time (confirmed bookings keep the fare they paid).
     * The departure time can change only while no seat is held or booked, so no passenger is surprised.
     */
    @Transactional
    public BusTrip updateTrip(OperatorAccess.Ctx ctx, Long tripId, TripUpdateRequest r) {
        BusTrip t = trips.findById(tripId).filter(x -> x.getOperatorId().equals(ctx.operatorId()))
                .orElseThrow(() -> ApiException.notFound("Trip"));
        if (!BusTrip.SCHEDULED.equals(t.getStatus())) throw ApiException.badRequest("TRIP_NOT_EDITABLE", "Only scheduled trips can be edited");
        String old = t.getDepartureAt() + " fare=" + t.getBaseFare();
        if (r.baseFare() != null) {
            if (r.baseFare().signum() <= 0) throw ApiException.badRequest("INVALID_FARE", "Base fare must be more than zero");
            t.setBaseFare(r.baseFare().setScale(2, java.math.RoundingMode.HALF_UP));
        }
        if (r.departureAt() != null && !r.departureAt().equals(t.getDepartureAt())) {
            if (r.departureAt().isBefore(Instant.now())) throw ApiException.badRequest("INVALID_DEPARTURE", "Departure must be in the future");
            boolean taken = tripSeats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(tripId).stream()
                    .anyMatch(s -> TripSeat.BOOKED.equals(s.getStatus()) || TripSeat.LOCKED.equals(s.getStatus()));
            if (taken) throw ApiException.conflict("TRIP_HAS_BOOKINGS",
                    "Seats are already booked or held. Cancel the trip (full refund) instead of moving it.");
            BusRoute route = routes.findById(t.getRouteId()).orElseThrow(() -> ApiException.notFound("Route"));
            Instant arrival = r.departureAt().plus(Duration.ofMinutes(route.getDurationMinutes()));
            Instant oldDep = t.getDepartureAt(), oldArr = t.getArrivalAt();
            t.setDepartureAt(Instant.EPOCH); // take this trip out of the busy check
            t.setArrivalAt(Instant.EPOCH);
            trips.saveAndFlush(t);
            if (trips.busBusy(t.getBusId(), r.departureAt(), arrival)) {
                t.setDepartureAt(oldDep);
                t.setArrivalAt(oldArr);
                throw ApiException.conflict("BUS_ALREADY_SCHEDULED", "This bus already has a trip at that time");
            }
            t.setDepartureAt(r.departureAt());
            t.setArrivalAt(arrival);
        }
        trips.save(t);
        audit.record(ctx.userId(), "BUS_TRIP_UPDATED", "BUS_TRIP", tripId, old, t.getDepartureAt() + " fare=" + t.getBaseFare(), r.reason());
        return t;
    }

    public List<BusTrip> operatorTrips(Long operatorId, LocalDate from, LocalDate to) {
        LocalDate f = from == null ? LocalDate.now(PricingService.IST) : from;
        LocalDate t = to == null ? f.plusDays(7) : to;
        return trips.forOperator(operatorId, f.atStartOfDay(PricingService.IST).toInstant(), t.plusDays(1).atStartOfDay(PricingService.IST).toInstant());
    }

    private static void requireApproved(OperatorAccess.Ctx ctx) {
        if (!BusOperator.APPROVED.equals(ctx.operator().getStatus())) {
            throw ApiException.forbidden("Your operator account is suspended. New trips cannot be created.");
        }
    }

    // ---------- Refund tiers ----------

    public record Tier(int hoursBeforeMin, int refundPercent) {}

    /** Replaces the refund tiers of an operator (operatorId null = platform default, Admin only). */
    @Transactional
    public List<CancellationRule> setTiers(Long operatorId, List<Tier> tiers, Long actorId, String reason) {
        if (tiers == null || tiers.isEmpty()) throw ApiException.badRequest("VALIDATION_FAILED", "At least one tier is required");
        for (Tier t : tiers) {
            if (t.hoursBeforeMin() < 0 || t.refundPercent() < 0 || t.refundPercent() > 100) {
                throw ApiException.badRequest("INVALID_TIER", "Hours must be 0 or more and refund 0-100%");
            }
        }
        List<CancellationRule> old = operatorId == null ? cancelRules.findByOperatorIdIsNull() : cancelRules.findByOperatorId(operatorId);
        String oldText = old.stream().filter(CancellationRule::isActive).map(c -> c.getHoursBeforeMin() + "h:" + c.getRefundPercent() + "%").toList().toString();
        old.forEach(c -> c.setActive(false));
        cancelRules.saveAll(old);
        List<CancellationRule> out = new ArrayList<>();
        for (Tier t : tiers) {
            CancellationRule c = new CancellationRule();
            c.setOperatorId(operatorId);
            c.setHoursBeforeMin(t.hoursBeforeMin());
            c.setRefundPercent(t.refundPercent());
            out.add(cancelRules.save(c));
        }
        audit.record(actorId, "CANCELLATION_TIERS_SET", "BUS_OPERATOR", operatorId == null ? "PLATFORM" : operatorId, oldText,
                tiers.stream().map(t -> t.hoursBeforeMin() + "h:" + t.refundPercent() + "%").toList().toString(), reason);
        return out;
    }

    public List<CancellationRule> tiers(Long operatorId) {
        List<CancellationRule> own = operatorId == null ? List.of() : cancelRules.findByOperatorIdAndActiveTrueOrderByHoursBeforeMinDesc(operatorId);
        return own.isEmpty() ? cancelRules.findByOperatorIdIsNullAndActiveTrueOrderByHoursBeforeMinDesc() : own;
    }
}
