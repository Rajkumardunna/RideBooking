package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bus search, filters, sorting, alternative dates, popular routes, seat map and trip details. */
@Service
public class SearchService {

    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final BusRepository buses;
    private final OperatorRepository operators;
    private final StopRepository stops;
    private final RouteRepository routes;
    private final PricingRuleRepository rules;
    private final PricingService pricing;
    private final SearchHistoryRepository history;
    private final CityRepository cities;
    private final BusStatsRepository stats;
    private final InventoryService inventory;
    private final SettingsService settings;

    public SearchService(TripRepository trips, TripSeatRepository seats, BusRepository buses, OperatorRepository operators,
                         StopRepository stops, RouteRepository routes, PricingRuleRepository rules, PricingService pricing,
                         SearchHistoryRepository history, CityRepository cities, BusStatsRepository stats, InventoryService inventory,
                         SettingsService settings) {
        this.trips = trips;
        this.seats = seats;
        this.buses = buses;
        this.operators = operators;
        this.stops = stops;
        this.routes = routes;
        this.rules = rules;
        this.pricing = pricing;
        this.history = history;
        this.cities = cities;
        this.stats = stats;
        this.inventory = inventory;
        this.settings = settings;
    }

    public record SearchRequest(Long fromCityId, Long toCityId, LocalDate date, Integer passengers, Boolean ac, String seatType,
                                LocalTime departFrom, LocalTime departTo, BigDecimal minPrice, BigDecimal maxPrice, Long operatorId,
                                BigDecimal minRating, List<String> amenities, String sort) {}

    public record TripCard(Long tripId, Long operatorId, String operatorName, BigDecimal operatorRating, int ratingCount,
                           String busName, boolean ac, String seatType, List<String> amenities, Instant departureAt,
                           Instant arrivalAt, int durationMinutes, long availableSeats, long totalSeats, BigDecimal fromPrice,
                           String status, int delayMinutes, boolean resaleAllowed) {}

    @Transactional
    public List<TripCard> search(SearchRequest r, Long userIdOrNull) {
        if (r.fromCityId() == null || r.toCityId() == null || r.date() == null) {
            throw ApiException.badRequest("VALIDATION_FAILED", "From city, To city and date are required");
        }
        if (r.date().isBefore(LocalDate.now(PricingService.IST))) throw ApiException.badRequest("DATE_IN_PAST", "Journey date cannot be in the past");
        if (userIdOrNull != null) {
            SearchHistory h = new SearchHistory();
            h.setUserId(userIdOrNull);
            h.setFromCityId(r.fromCityId());
            h.setToCityId(r.toCityId());
            h.setJourneyDate(r.date());
            history.save(h);
        }
        List<TripCard> cards = cardsFor(r.fromCityId(), r.toCityId(), r.date());
        int pax = r.passengers() == null ? 1 : Math.max(1, r.passengers());
        Set<String> wanted = r.amenities() == null ? Set.of() : r.amenities().stream().map(String::toUpperCase).collect(Collectors.toSet());
        java.util.stream.Stream<TripCard> s = cards.stream()
                .filter(c -> c.availableSeats() >= pax)
                .filter(c -> r.ac() == null || c.ac() == r.ac())
                .filter(c -> r.seatType() == null || r.seatType().isBlank() || r.seatType().equals(c.seatType()))
                .filter(c -> r.operatorId() == null || r.operatorId().equals(c.operatorId()))
                .filter(c -> r.minRating() == null || c.operatorRating().compareTo(r.minRating()) >= 0)
                .filter(c -> r.minPrice() == null || (c.fromPrice() != null && c.fromPrice().compareTo(r.minPrice()) >= 0))
                .filter(c -> r.maxPrice() == null || (c.fromPrice() != null && c.fromPrice().compareTo(r.maxPrice()) <= 0))
                .filter(c -> c.amenities().containsAll(wanted))
                .filter(c -> {
                    LocalTime t = c.departureAt().atZone(PricingService.IST).toLocalTime();
                    return (r.departFrom() == null || !t.isBefore(r.departFrom())) && (r.departTo() == null || !t.isAfter(r.departTo()));
                });
        Comparator<TripCard> cmp = switch (r.sort() == null ? "EARLIEST" : r.sort()) {
            case "LOWEST_PRICE" -> Comparator.comparing(TripCard::fromPrice, Comparator.nullsLast(Comparator.naturalOrder()));
            case "SHORTEST" -> Comparator.comparingInt(TripCard::durationMinutes);
            case "HIGHEST_RATED" -> Comparator.comparing(TripCard::operatorRating).reversed();
            default -> Comparator.comparing(TripCard::departureAt);
        };
        return s.sorted(cmp.thenComparing(TripCard::departureAt)).toList();
    }

    /** All bookable trips for one route and day (no filters). */
    List<TripCard> cardsFor(Long from, Long to, LocalDate date) {
        Instant start = date.atStartOfDay(PricingService.IST).toInstant();
        Instant end = date.plusDays(1).atStartOfDay(PricingService.IST).toInstant();
        Instant now = Instant.now();
        List<BusTrip> list = trips.searchWindow(from, to, start, end).stream().filter(t -> t.getDepartureAt().isAfter(now)).toList();
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(BusTrip::getId).toList();
        Map<Long, Long> avail = toMap(seats.availableCounts(ids));
        Map<Long, Long> total = toMap(seats.totalCounts(ids));
        List<TripCard> out = new ArrayList<>();
        for (BusTrip t : list) {
            BusOperator op = operators.findById(t.getOperatorId()).orElse(null);
            Bus bus = buses.findById(t.getBusId()).orElse(null);
            if (op == null || bus == null || !BusOperator.APPROVED.equals(op.getStatus()) || !bus.isActive()) continue; // suspended operators hidden
            List<PricingRule> applicable = rules.applicable(t.getOperatorId(), t.getRouteId());
            BigDecimal from0 = seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(t.getId()).stream()
                    .filter(x -> TripSeat.AVAILABLE.equals(x.getStatus()))
                    .map(TripSeat::getSeatType).distinct()
                    .map(st -> pricing.seatPrice(t, st, now, applicable))
                    .min(Comparator.naturalOrder()).orElse(null);
            out.add(new TripCard(t.getId(), op.getId(), op.getName(), op.getRatingAvg(), op.getRatingCount(), bus.getName(), bus.isAc(),
                    bus.getSeatType(), bus.amenityList(), t.getDepartureAt(), t.getArrivalAt(), t.durationMinutes(),
                    avail.getOrDefault(t.getId(), 0L), total.getOrDefault(t.getId(), 0L), from0, t.getStatus(), t.getDelayMinutes(),
                    op.isSupportsTransfer()));
        }
        return out;
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] r : rows) m.put(((Number) r[0]).longValue(), ((Number) r[1]).longValue());
        return m;
    }

    public record DateOption(LocalDate date, int trips, BigDecimal lowestPrice) {}

    /** Three days before and after the chosen date, with trip count and lowest price. */
    public List<DateOption> alternativeDates(Long from, Long to, LocalDate date) {
        LocalDate today = LocalDate.now(PricingService.IST);
        List<DateOption> out = new ArrayList<>();
        for (int i = -3; i <= 3; i++) {
            LocalDate d = date.plusDays(i);
            if (i == 0 || d.isBefore(today)) continue;
            List<TripCard> c = cardsFor(from, to, d).stream().filter(x -> x.availableSeats() > 0).toList();
            out.add(new DateOption(d, c.size(), c.stream().map(TripCard::fromPrice).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null)));
        }
        return out;
    }

    /**
     * The first day after [date] (within 60 days) that has a bookable trip on this route, so an empty search can
     * point the customer to it. Null when nothing is scheduled.
     */
    public DateOption nextAvailable(Long from, Long to, LocalDate date) {
        LocalDate today = LocalDate.now(PricingService.IST);
        LocalDate startDay = (date == null || date.isBefore(today) ? today : date).plusDays(1);
        Instant now = Instant.now();
        Instant start = startDay.atStartOfDay(PricingService.IST).toInstant();
        Instant end = startDay.plusDays(60).atStartOfDay(PricingService.IST).toInstant();
        for (BusTrip t : trips.searchWindow(from, to, start, end)) {
            if (!t.getDepartureAt().isAfter(now)) continue;
            LocalDate d = t.getDepartureAt().atZone(PricingService.IST).toLocalDate();
            List<TripCard> c = cardsFor(from, to, d).stream().filter(x -> x.availableSeats() > 0).toList();
            if (!c.isEmpty()) {
                return new DateOption(d, c.size(), c.stream().map(TripCard::fromPrice).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null));
            }
        }
        return null;
    }

    public record RouteOption(Long fromCityId, String fromCity, Long toCityId, String toCity) {}

    /** Most booked routes in the last 30 days; if there are none yet, active routes between popular cities. */
    public List<RouteOption> popularRoutes() {
        List<RouteOption> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object[] row : stats.popularRoutes(Instant.now().minus(java.time.Duration.ofDays(30)))) {
            add(out, seen, ((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        for (BusRoute r : routes.findByActiveTrue()) {
            if (out.size() >= 10) break;
            add(out, seen, r.getFromCityId(), r.getToCityId());
        }
        return out;
    }

    private void add(List<RouteOption> out, Set<String> seen, Long f, Long t) {
        if (!seen.add(f + "-" + t)) return;
        City a = cities.findById(f).orElse(null);
        City b = cities.findById(t).orElse(null);
        if (a != null && b != null) out.add(new RouteOption(f, a.getName(), t, b.getName()));
    }

    public record RecentSearch(Long fromCityId, String fromCity, Long toCityId, String toCity, LocalDate journeyDate) {}

    public List<RecentSearch> recent(Long userId) {
        Set<String> seen = new HashSet<>();
        List<RecentSearch> out = new ArrayList<>();
        for (SearchHistory h : history.findTop20ByUserIdOrderByCreatedAtDesc(userId)) {
            if (!seen.add(h.getFromCityId() + "-" + h.getToCityId() + "-" + h.getJourneyDate())) continue;
            out.add(new RecentSearch(h.getFromCityId(), cities.findById(h.getFromCityId()).map(City::getName).orElse("?"),
                    h.getToCityId(), cities.findById(h.getToCityId()).map(City::getName).orElse("?"), h.getJourneyDate()));
            if (out.size() >= 8) break;
        }
        return out;
    }

    public record NearbyStop(Long stopId, Long routeId, String name, String address, double distanceKm, Long cityId) {}

    public List<NearbyStop> nearbyBoardingPoints(double lat, double lng, double radiusKm) {
        double r = Math.min(Math.max(radiusKm, 0.5), 25);
        return stops.findByStopTypeAndLatitudeIsNotNull("BOARDING").stream()
                .map(s -> new NearbyStop(s.getId(), s.getRouteId(), s.getName(), s.getAddress(),
                        Math.round(GeoUtils.distanceKm(lat, lng, s.getLatitude(), s.getLongitude()) * 100) / 100.0, s.getCityId()))
                .filter(n -> n.distanceKm() <= r)
                .sorted(Comparator.comparingDouble(NearbyStop::distanceKm)).limit(20).toList();
    }

    public record TripDetail(TripCard card, List<RouteStop> boardingPoints, List<RouteStop> droppingPoints,
                             List<CancellationRule> cancellationPolicy, String operatorContact) {}

    public TripDetail detail(Long tripId) {
        BusTrip t = trips.findById(tripId).filter(BusTrip::isPublished).orElseThrow(() -> ApiException.notFound("Trip"));
        LocalDate day = t.getDepartureAt().atZone(PricingService.IST).toLocalDate();
        TripCard card = cardsFor(t.getFromCityId(), t.getToCityId(), day).stream().filter(c -> c.tripId().equals(tripId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Trip"));
        List<RouteStop> all = stops.findByRouteIdOrderByMinutesFromStartAsc(t.getRouteId());
        BusOperator op = operators.findById(t.getOperatorId()).orElseThrow();
        return new TripDetail(card, all.stream().filter(s -> "BOARDING".equals(s.getStopType())).toList(),
                all.stream().filter(s -> "DROPPING".equals(s.getStopType())).toList(), inventory.tiers(t.getOperatorId()), op.getContactPhone());
    }

    public List<TripDetail> compare(List<Long> tripIds) {
        if (tripIds == null || tripIds.isEmpty() || tripIds.size() > 4) throw ApiException.badRequest("VALIDATION_FAILED", "Compare 1 to 4 trips");
        return tripIds.stream().map(this::detail).toList();
    }

    /** Seat status: AVAILABLE, LOCKED, BOOKED, BLOCKED. "SELECTED" is shown by the app for seats it holds (lockedByMe). */
    public record SeatView(String seatNumber, String deck, int row, int col, String seatType, String position, boolean ladiesOnly,
                           String status, boolean lockedByMe, BigDecimal price, String bookedGender, String genderOnly) {}

    public List<SeatView> seatMap(Long tripId, Long userIdOrNull, java.util.function.Function<Long, String> bookedGender) {
        BusTrip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        Instant now = Instant.now();
        List<PricingRule> applicable = rules.applicable(t.getOperatorId(), t.getRouteId());
        Map<String, BigDecimal> priceByType = new HashMap<>();
        List<TripSeat> all = seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(tripId);
        boolean genderRule = settings.getBool(SeatGenderRule.SETTING, true);
        return all.stream().map(s -> {
            // A cancelled trip cannot be booked: show every seat as blocked, not as free.
            String status = BusTrip.CANCELLED.equals(t.getStatus()) ? TripSeat.BLOCKED : s.getStatus();
            boolean mine = false;
            if (TripSeat.LOCKED.equals(status)) {
                boolean expired = s.getLockExpiresAt() != null && s.getLockExpiresAt().isBefore(now) && s.getBookingId() == null;
                if (expired) status = TripSeat.AVAILABLE;
                else mine = userIdOrNull != null && userIdOrNull.equals(s.getLockedByUserId());
            }
            BigDecimal price = mine && s.getLockedFare() != null ? s.getLockedFare()
                    : priceByType.computeIfAbsent(s.getSeatType(), st -> pricing.seatPrice(t, st, now, applicable));
            // Booked neighbour gender helps women choose seats next to women (shown only as M/F, no names).
            String g = TripSeat.BOOKED.equals(status) ? bookedGender.apply(s.getId()) : null;
            // Free seat next to a booked stranger: only a traveller of the same gender may take it (FEMALE, MALE or NONE).
            String only = genderRule && !TripSeat.BOOKED.equals(status) ? SeatGenderRule.requiredGender(s, all, bookedGender) : null;
            return new SeatView(s.getSeatNumber(), s.getDeck(), s.getRowNo(), s.getColNo(), s.getSeatType(), s.getPosition(),
                    s.isLadiesOnly(), status, mine, price, g, only);
        }).toList();
    }
}
