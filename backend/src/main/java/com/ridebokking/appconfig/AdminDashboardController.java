package com.ridebokking.appconfig;

import com.ridebokking.geo.AdminScope;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin dashboard numbers. Each module's table is checked first (information_schema), so the
 * summary works even when a module is not installed yet; missing parts come back as null.
 * City Admin: numbers are limited to their cities where the table has a city_id column;
 * numbers that cannot be split by city are hidden (null) for City Admin.
 */
@RestController
public class AdminDashboardController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final AdminScope scope;

    public AdminDashboardController(JdbcTemplate jdbc, AdminScope scope) {
        this.jdbc = jdbc;
        this.scope = scope;
    }

    @GetMapping("/api/admin/dashboard/summary")
    public Map<String, Object> summary() {
        List<Long> cities = scope.cityFilter(); // null = all cities
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", LocalDate.now(IST));
        out.put("cityScoped", cities != null);
        List<String> notAvailable = new ArrayList<>();

        out.put("usersActive", cities == null ? count("users", "status = 'ACTIVE'", null) : null);
        out.put("usersTotal", cities == null ? count("users", "status <> 'DELETED'", null) : null);

        out.put("busBookingsTotal", countOpt("bus_bookings", null, cities, notAvailable));
        out.put("busBookingsConfirmed", countOpt("bus_bookings", "status = 'CONFIRMED'", cities, notAvailable));
        out.put("localRidesTotal", countOpt("local_rides", null, cities, notAvailable));
        out.put("localRidesActive", countOpt("local_rides", "status in ('REQUESTED','SEARCHING','ACCEPTED','ARRIVING','ARRIVED','STARTED')", cities, notAvailable));
        out.put("friendlyRideTrips", countOpt("fr_trips", null, cities, notAvailable));

        if (cities == null) {
            Map<String, Object> revenue = new LinkedHashMap<>();
            revenue.put("successfulPayments", count("payments", "status in ('SUCCESS','PARTIALLY_REFUNDED','REFUNDED')", null));
            revenue.put("grossAmount", jdbc.queryForObject(
                    "select coalesce(sum(amount),0) from payments where status in ('SUCCESS','PARTIALLY_REFUNDED','REFUNDED')", java.math.BigDecimal.class));
            revenue.put("refundedAmount", jdbc.queryForObject("select coalesce(sum(refunded_amount),0) from payments", java.math.BigDecimal.class));
            out.put("revenue", revenue);
            out.put("refundsPending", count("refunds", "status in ('PENDING','PROCESSING','FAILED')", null));
            out.put("refundsCompleted", count("refunds", "status = 'COMPLETED'", null));
            out.put("openSos", countOpt("sos_incidents", "status in ('OPEN','ACKNOWLEDGED')", null, notAvailable));
            out.put("openTickets", countOpt("support_tickets", "status in ('OPEN','IN_PROGRESS')", null, notAvailable));
            out.put("openUserReports", countOpt("user_reports", "status = 'OPEN'", null, notAvailable));
        } else {
            out.put("revenue", null);
            out.put("openSos", null);
            out.put("openTickets", null);
        }
        out.put("pendingDriverVerifications", countOpt("driver_profiles", "status in ('PENDING','MORE_INFO','SUBMITTED','UNDER_REVIEW')", cities, notAvailable));
        out.put("pendingOperatorApprovals", cities == null
                ? countOpt("bus_operators", "status in ('PENDING','UNDER_REVIEW','MORE_INFO')", null, notAvailable) : null);
        out.put("notAvailable", notAvailable);
        return out;
    }

    private boolean tableExists(String table) {
        Integer n = jdbc.queryForObject("select count(*) from information_schema.tables where table_schema = current_schema() and table_name = ?",
                Integer.class, table);
        return n != null && n > 0;
    }

    private boolean columnExists(String table, String column) {
        Integer n = jdbc.queryForObject("select count(*) from information_schema.columns where table_schema = current_schema() and table_name = ? and column_name = ?",
                Integer.class, table, column);
        return n != null && n > 0;
    }

    /** Returns null (and notes it) when the table or a needed column is missing, or the number cannot be city-scoped. */
    private Long countOpt(String table, String where, List<Long> cities, List<String> notAvailable) {
        if (!tableExists(table)) { notAvailable.add(table); return null; }
        if (where != null && where.startsWith("status") && !columnExists(table, "status")) { notAvailable.add(table + ".status"); return null; }
        if (cities != null && !columnExists(table, "city_id")) return null;
        try {
            return count(table, where, cities);
        } catch (RuntimeException e) {
            notAvailable.add(table);
            return null;
        }
    }

    /** Table names and conditions are fixed strings in this class; only city ids are dynamic and they are numbers. */
    private Long count(String table, String where, List<Long> cities) {
        StringBuilder sql = new StringBuilder("select count(*) from ").append(table).append(" where 1=1");
        if (where != null) sql.append(" and ").append(where);
        if (cities != null) {
            sql.append(" and city_id in (").append(cities.stream().map(String::valueOf).collect(Collectors.joining(","))).append(")");
        }
        return jdbc.queryForObject(sql.toString(), Long.class);
    }
}
