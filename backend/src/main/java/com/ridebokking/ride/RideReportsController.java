package com.ridebokking.ride;

import com.ridebokking.common.ApiException;
import com.ridebokking.friendlyride.FrTrip;
import com.ridebokking.friendlyride.FriendlyRideRepositories.FrTripRepository;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.localride.LocalRide;
import com.ridebokking.localride.LocalRideRepositories.LocalRideRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin reports for LocalRide and FriendlyRide by day (India time), as JSON or CSV.
 * City Admin gets only their assigned cities. Read-only.
 */
@RestController
public class RideReportsController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int MAX_DAYS = 366;

    private final LocalRideRepository localRides;
    private final FrTripRepository frTrips;
    private final AdminScope scope;

    public RideReportsController(LocalRideRepository localRides, FrTripRepository frTrips, AdminScope scope) {
        this.localRides = localRides;
        this.frTrips = frTrips;
        this.scope = scope;
    }

    /** One row per day and vehicle type. Revenue = final fare of completed rides; fees = cancellation fees charged. */
    public record LocalRideRow(LocalDate day, String vehicleType, long requested, long completed, long cancelled, long noDriver,
                               BigDecimal revenue, BigDecimal cancellationFees) {}

    /** One row per day. Seats booked = total seats minus seats still free. FriendlyRide has no platform fee at launch. */
    public record FriendlyRideRow(LocalDate day, long trips, long completed, long cancelled, long seatsOffered, long seatsBooked) {}

    @GetMapping("/api/admin/reports/localride")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public ResponseEntity<?> localRide(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                       @RequestParam(required = false) String format) {
        LocalDate[] range = range(from, to);
        List<Long> cities = scope.cityFilter();
        Map<String, long[]> counts = new TreeMap<>();
        Map<String, BigDecimal[]> money = new TreeMap<>();
        for (LocalRide r : localRides.findByRequestedAtGreaterThanEqualAndRequestedAtLessThan(start(range[0]), start(range[1].plusDays(1)))) {
            if (cities != null && !cities.contains(r.getCityId())) continue;
            String key = r.getRequestedAt().atZone(IST).toLocalDate() + "|" + r.getVehicleType();
            long[] c = counts.computeIfAbsent(key, k -> new long[4]);
            BigDecimal[] m = money.computeIfAbsent(key, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            c[0]++;
            String s = r.getStatus();
            if (LocalRide.COMPLETED.equals(s)) {
                c[1]++;
                if (r.getFinalFare() != null) m[0] = m[0].add(r.getFinalFare());
            } else if (s != null && s.startsWith("CANCELLED")) {
                c[2]++;
            } else if (LocalRide.NO_DRIVER.equals(s)) {
                c[3]++;
            }
            if (r.getCancellationFee() != null) m[1] = m[1].add(r.getCancellationFee());
        }
        List<LocalRideRow> rows = new ArrayList<>();
        counts.forEach((k, c) -> {
            String[] p = k.split("\\|");
            BigDecimal[] m = money.get(k);
            rows.add(new LocalRideRow(LocalDate.parse(p[0]), p[1], c[0], c[1], c[2], c[3], m[0], m[1]));
        });
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(rows);
        StringBuilder sb = new StringBuilder("day,vehicle_type,requested,completed,cancelled,no_driver,revenue,cancellation_fees\n");
        for (LocalRideRow r : rows) {
            sb.append(r.day()).append(',').append(csv(r.vehicleType())).append(',').append(r.requested()).append(',').append(r.completed())
                    .append(',').append(r.cancelled()).append(',').append(r.noDriver()).append(',').append(r.revenue().toPlainString())
                    .append(',').append(r.cancellationFees().toPlainString()).append('\n');
        }
        return csvResponse("localride-report-" + range[0] + "-to-" + range[1] + ".csv", sb.toString());
    }

    @GetMapping("/api/admin/reports/friendlyride")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public ResponseEntity<?> friendlyRide(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          @RequestParam(required = false) String format) {
        LocalDate[] range = range(from, to);
        List<Long> cities = scope.cityFilter();
        Map<LocalDate, long[]> byDay = new TreeMap<>();
        for (FrTrip t : frTrips.findByDepartureAtGreaterThanEqualAndDepartureAtLessThan(start(range[0]), start(range[1].plusDays(1)))) {
            if (cities != null && !cities.contains(t.getFromCityId()) && !cities.contains(t.getToCityId())) continue;
            long[] c = byDay.computeIfAbsent(t.getDepartureAt().atZone(IST).toLocalDate(), k -> new long[5]);
            c[0]++;
            if ("COMPLETED".equals(t.getStatus())) c[1]++;
            if ("CANCELLED".equals(t.getStatus())) c[2]++;
            c[3] += t.getTotalSeats();
            if (!"CANCELLED".equals(t.getStatus())) c[4] += Math.max(0, t.getTotalSeats() - t.getAvailableSeats());
        }
        List<FriendlyRideRow> rows = new ArrayList<>();
        byDay.forEach((d, c) -> rows.add(new FriendlyRideRow(d, c[0], c[1], c[2], c[3], c[4])));
        if (!"csv".equalsIgnoreCase(format)) return ResponseEntity.ok(rows);
        StringBuilder sb = new StringBuilder("day,trips,completed,cancelled,seats_offered,seats_booked\n");
        for (FriendlyRideRow r : rows) {
            sb.append(r.day()).append(',').append(r.trips()).append(',').append(r.completed()).append(',').append(r.cancelled())
                    .append(',').append(r.seatsOffered()).append(',').append(r.seatsBooked()).append('\n');
        }
        return csvResponse("friendlyride-report-" + range[0] + "-to-" + range[1] + ".csv", sb.toString());
    }

    private static LocalDate[] range(LocalDate from, LocalDate to) {
        LocalDate t = to == null ? LocalDate.now(IST) : to;
        LocalDate f = from == null ? t.minusDays(29) : from;
        if (f.isAfter(t)) throw ApiException.badRequest("VALIDATION_FAILED", "'from' must be on or before 'to'");
        if (f.plusDays(MAX_DAYS).isBefore(t)) throw ApiException.badRequest("RANGE_TOO_LONG", "At most one year at a time");
        return new LocalDate[]{f, t};
    }

    private static java.time.Instant start(LocalDate d) { return d.atStartOfDay(IST).toInstant(); }

    /** Plain values only; quotes values that could break CSV or start a spreadsheet formula. */
    private static String csv(String v) {
        if (v == null) return "";
        String s = v.replace("\"", "\"\"");
        if (s.matches("^[=+\\-@].*")) s = "'" + s;
        return s.contains(",") || s.contains("\n") || s.contains("\"") ? "\"" + s + "\"" : s;
    }

    private static ResponseEntity<String> csvResponse(String fileName, String body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(body);
    }
}
