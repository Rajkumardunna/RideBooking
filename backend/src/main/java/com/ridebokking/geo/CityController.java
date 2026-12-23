package com.ridebokking.geo;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.geo.GeoRepositories.ServiceAreaRepository;
import com.ridebokking.localride.FareConfig;
import com.ridebokking.localride.LocalRideRepositories.FareConfigRepository;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class CityController {

    private static final List<String> VEHICLE_ORDER = List.of("BIKE", "AUTO", "CAB");

    private final CityRepository cities;
    private final ServiceAreaRepository areas;
    private final AdminScope scope;
    private final AuditService audit;
    private final FareConfigRepository fares;

    public CityController(CityRepository cities, ServiceAreaRepository areas, AdminScope scope, AuditService audit, FareConfigRepository fares) {
        this.cities = cities;
        this.areas = areas;
        this.scope = scope;
        this.audit = audit;
        this.fares = fares;
    }

    // ---------- Public ----------

    @GetMapping("/api/public/cities")
    public List<City> list(@RequestParam(required = false) String q) {
        List<City> found = q == null || q.isBlank() ? cities.findByActiveTrueOrderByNameAsc()
                : cities.findByActiveTrueAndNameContainingIgnoreCaseOrderByNameAsc(q.trim());
        Map<Long, List<String>> vehicles = fares.findByActiveTrue().stream()
                .sorted(Comparator.comparingInt(f -> VEHICLE_ORDER.indexOf(f.getVehicleType())))
                .collect(Collectors.groupingBy(FareConfig::getCityId, Collectors.mapping(FareConfig::getVehicleType, Collectors.toList())));
        found.forEach(c -> c.setLocalRideVehicles(vehicles.getOrDefault(c.getId(), List.of())));
        return found;
    }

    @GetMapping("/api/public/cities/popular")
    public List<City> popular() {
        return cities.findByActiveTrueAndPopularTrueOrderByNameAsc();
    }

    @GetMapping("/api/public/service-areas")
    public List<ServiceArea> serviceAreas(@RequestParam Long cityId) {
        return areas.findByCityIdAndActiveTrue(cityId);
    }

    // ---------- Admin ----------

    public record CityRequest(@NotBlank @Size(max = 80) String name, @NotBlank @Size(max = 80) String state, @NotBlank @Size(max = 10) String code,
                              @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
                              @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
                              String defaultLanguage, Boolean popular, Boolean active, Boolean busEnabled,
                              Boolean friendlyRideEnabled, Boolean localRideEnabled, String reason,
                              @Size(max = 80) String country, @Size(max = 80) String district,
                              @Size(max = 80) String subDistrict, @Size(max = 120) String village) {}

    public record AreaRequest(@NotNull Long cityId, @NotBlank String name,
                              @NotNull BigDecimal centerLat, @NotNull BigDecimal centerLng,
                              @NotNull @DecimalMin("0.5") @DecimalMax("100") BigDecimal radiusKm, Boolean active, String reason) {}

    @GetMapping("/api/admin/cities")
    public List<City> adminList() {
        var filter = scope.allowedCityIds();
        return cities.findAllByOrderByNameAsc().stream().filter(c -> filter == null || filter.contains(c.getId())).toList();
    }

    @PostMapping("/api/admin/cities")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public City create(@Valid @RequestBody CityRequest r) {
        if (cities.findByCodeIgnoreCase(r.code()).isPresent()) throw ApiException.conflict("CITY_CODE_EXISTS", "City code already exists");
        City c = new City();
        apply(c, r);
        cities.save(c);
        audit.record(CurrentUser.id(), "CITY_CREATED", "CITY", c.getId(), null, c.getName(), r.reason());
        return c;
    }

    /**
     * Turning a service off for a city stops NEW bookings only. Confirmed trips are never
     * cancelled silently (each module checks the flag only when a new booking is made).
     */
    @PutMapping("/api/admin/cities/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    @Transactional
    public City update(@PathVariable Long id, @Valid @RequestBody CityRequest r) {
        scope.checkCity(id);
        if (r.reason() == null || r.reason().isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        City c = cities.findById(id).orElseThrow(() -> ApiException.notFound("City"));
        String old = describe(c);
        apply(c, r);
        cities.save(c);
        audit.record(CurrentUser.id(), "CITY_UPDATED", "CITY", id, old, describe(c), r.reason());
        return c;
    }

    @GetMapping("/api/admin/service-areas")
    public List<ServiceArea> adminAreas(@RequestParam Long cityId) {
        scope.checkCity(cityId);
        return areas.findByCityIdOrderByNameAsc(cityId);
    }

    @PostMapping("/api/admin/service-areas")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    @Transactional
    public ServiceArea createArea(@Valid @RequestBody AreaRequest r) {
        scope.checkCity(r.cityId());
        ServiceArea a = new ServiceArea();
        applyArea(a, r);
        areas.save(a);
        audit.record(CurrentUser.id(), "SERVICE_AREA_CREATED", "SERVICE_AREA", a.getId(), null, a.getName() + " r=" + a.getRadiusKm(), r.reason());
        return a;
    }

    @PutMapping("/api/admin/service-areas/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    @Transactional
    public ServiceArea updateArea(@PathVariable Long id, @Valid @RequestBody AreaRequest r) {
        ServiceArea a = areas.findById(id).orElseThrow(() -> ApiException.notFound("Service area"));
        scope.checkCity(a.getCityId());
        scope.checkCity(r.cityId());
        String old = a.getName() + " r=" + a.getRadiusKm() + " active=" + a.isActive();
        applyArea(a, r);
        areas.save(a);
        audit.record(CurrentUser.id(), "SERVICE_AREA_UPDATED", "SERVICE_AREA", id, old, a.getName() + " r=" + a.getRadiusKm() + " active=" + a.isActive(), r.reason());
        return a;
    }

    private static void apply(City c, CityRequest r) {
        c.setName(r.name().trim());
        c.setState(r.state().trim());
        // Older clients send no country/district: keep what the city already has.
        if (r.country() != null && !r.country().isBlank()) c.setCountry(r.country().trim());
        if (r.district() != null) c.setDistrict(r.district().isBlank() ? null : r.district().trim());
        if (r.subDistrict() != null) c.setSubDistrict(r.subDistrict().isBlank() ? null : r.subDistrict().trim());
        if (r.village() != null) c.setVillage(r.village().isBlank() ? null : r.village().trim());
        c.setCode(r.code().trim().toUpperCase());
        c.setLatitude(r.latitude());
        c.setLongitude(r.longitude());
        if (r.defaultLanguage() != null) c.setDefaultLanguage(r.defaultLanguage());
        if (r.popular() != null) c.setPopular(r.popular());
        if (r.active() != null) c.setActive(r.active());
        if (r.busEnabled() != null) c.setBusEnabled(r.busEnabled());
        if (r.friendlyRideEnabled() != null) c.setFriendlyRideEnabled(r.friendlyRideEnabled());
        if (r.localRideEnabled() != null) c.setLocalRideEnabled(r.localRideEnabled());
    }

    private static void applyArea(ServiceArea a, AreaRequest r) {
        a.setCityId(r.cityId());
        a.setName(r.name().trim());
        a.setCenterLat(r.centerLat());
        a.setCenterLng(r.centerLng());
        a.setRadiusKm(r.radiusKm());
        if (r.active() != null) a.setActive(r.active());
    }

    private static String describe(City c) {
        return Map.of("place", c.getName() + ", " + (c.getVillage() == null ? "" : c.getVillage() + ", ")
                        + (c.getSubDistrict() == null ? "" : c.getSubDistrict() + ", ")
                        + (c.getDistrict() == null ? "" : c.getDistrict() + ", ") + c.getState() + ", " + c.getCountry(),
                "active", c.isActive(), "bus", c.isBusEnabled(), "friendly", c.isFriendlyRideEnabled(),
                "local", c.isLocalRideEnabled(), "lang", c.getDefaultLanguage(), "popular", c.isPopular()).toString();
    }
}
