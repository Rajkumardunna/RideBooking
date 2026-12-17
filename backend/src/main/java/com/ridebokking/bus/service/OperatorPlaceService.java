package com.ridebokking.bus.service;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A bus route can start or end at any town or village in India (official lists in the portal). When that place is not yet
 * a RideBooking city, it is added as a bus-only place (FriendlyRide and LocalRide stay off until an admin turns them on).
 * The same name in the same state and district is reused, never added twice.
 */
@Service
public class OperatorPlaceService {

    private final CityRepository cities;
    private final AuditService audit;

    public OperatorPlaceService(CityRepository cities, AuditService audit) {
        this.cities = cities;
        this.audit = audit;
    }

    public record PlaceRequest(String name, String state, String district, String subDistrict, String village, BigDecimal latitude, BigDecimal longitude) {}

    @Transactional
    public City findOrAdd(OperatorAccess.Ctx ctx, PlaceRequest r) {
        String name = clean(r.name(), 80), state = clean(r.state(), 80), district = clean(r.district(), 80);
        if (name == null || state == null) throw ApiException.badRequest("VALIDATION_FAILED", "Choose the state and the town or village");
        for (City c : cities.findByNameIgnoreCase(name)) {
            if (c.getState().equalsIgnoreCase(state) && (district == null || c.getDistrict() == null || c.getDistrict().equalsIgnoreCase(district))) {
                if (!c.isActive() || !c.isBusEnabled()) throw ApiException.conflict("PLACE_TURNED_OFF", name + " is turned off for buses by RideBooking. Ask support.");
                return c;
            }
        }
        if (r.latitude() == null || r.longitude() == null || r.latitude().abs().compareTo(BigDecimal.valueOf(90)) > 0
                || r.longitude().abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw ApiException.badRequest("LOCATION_REQUIRED", "Give the location of " + name + " (paste a Google Maps link in its stop)");
        }
        City c = new City();
        c.setName(name);
        c.setState(state);
        c.setCountry("India");
        c.setDistrict(district);
        c.setSubDistrict(clean(r.subDistrict(), 80));
        c.setVillage(clean(r.village(), 120));
        c.setCode(newCode(name));
        c.setLatitude(r.latitude().setScale(6, RoundingMode.HALF_UP));
        c.setLongitude(r.longitude().setScale(6, RoundingMode.HALF_UP));
        c.setBusEnabled(true);
        c.setFriendlyRideEnabled(false);
        c.setLocalRideEnabled(false);
        c.setPopular(false);
        cities.save(c);
        audit.record(ctx.userId(), "CITY_ADDED_BY_OPERATOR", "CITY", c.getId(), null,
                name + ", " + Objects.toString(district, "-") + ", " + state + " (operator " + ctx.operatorId() + ")", "Bus route place");
        return c;
    }

    /** Unique code of at most 10 characters: up to 6 letters of the name and a number. */
    private String newCode(String name) {
        String base = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (base.isEmpty()) base = "PLC";
        base = base.substring(0, Math.min(6, base.length()));
        if (cities.findByCodeIgnoreCase(base).isEmpty()) return base;
        for (int i = 2; i < 10000; i++) {
            String code = base + i;
            if (cities.findByCodeIgnoreCase(code).isEmpty()) return code;
        }
        throw new IllegalStateException("No free city code for " + name);
    }

    private static String clean(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw ApiException.badRequest("VALIDATION_FAILED", "Name is too long: " + t);
        return t;
    }
}
