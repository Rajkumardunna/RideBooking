package com.ridebokking.geo;

import com.ridebokking.common.ApiException;
import com.ridebokking.geo.GeoRepositories.AdminCityScopeRepository;
import com.ridebokking.security.AuthUser;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.user.Role;
import com.ridebokking.user.UserRepository;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * City Admin rule: a City Admin can only see and change data of their assigned cities.
 * Super Admin sees all cities. A Support Admin with assigned cities sees only those cities;
 * a Support Admin with no assigned cities sees all cities.
 * Every admin service that returns city data must call allowedCityIds() or checkCity().
 * Support data without a city of its own (tickets, SOS, reports, payments) is scoped by the person
 * it belongs to: checkUser() / cityFilter() with the people of those cities (UserRepository.CITY_LINK).
 */
@Component
public class AdminScope {

    private final AdminCityScopeRepository scopes;
    private final UserRepository users;

    public AdminScope(AdminCityScopeRepository scopes, UserRepository users) {
        this.scopes = scopes;
        this.users = users;
    }

    /** null means "all cities". An empty set means "no cities". */
    public Set<Long> allowedCityIds() {
        AuthUser u = CurrentUser.require();
        if (u.has(Role.SUPER_ADMIN)) return null;
        if (u.has(Role.CITY_ADMIN)) return Set.copyOf(scopes.cityIdsFor(u.id()));
        if (u.has(Role.SUPPORT_ADMIN)) {
            List<Long> cities = scopes.cityIdsFor(u.id());
            return cities.isEmpty() ? null : Set.copyOf(cities);
        }
        return Set.of();
    }

    public void checkCity(Long cityId) {
        Set<Long> allowed = allowedCityIds();
        if (allowed != null && (cityId == null || !allowed.contains(cityId))) {
            throw ApiException.forbidden("This city is not assigned to you");
        }
    }

    /**
     * For data that belongs to a person (support ticket, SOS, report, payment): a city-limited admin may only open it
     * when that person is linked to one of their cities (driver registered there, or a LocalRide there).
     */
    public void checkUser(Long userId) {
        List<Long> cities = cityFilter();
        if (cities != null && (userId == null || !users.isInCities(userId, cities))) {
            throw ApiException.forbidden("This is not in your cities");
        }
    }

    /** Like checkUser, for data that belongs to two people (a report): one of them must be in the admin's cities. */
    public void checkAnyUser(Long a, Long b) {
        List<Long> cities = cityFilter();
        if (cities == null) return;
        boolean ok = (a != null && users.isInCities(a, cities)) || (b != null && users.isInCities(b, cities));
        if (!ok) throw ApiException.forbidden("This is not in your cities");
    }

    /** True when the current admin is limited to some cities (City Admin, or Support Admin with assigned cities). */
    public boolean isCityLimited() {
        return allowedCityIds() != null;
    }

    /** Platform-wide totals (all accounts, all payments) are only for admins who see every city. */
    public void requireAllCities() {
        if (isCityLimited()) throw ApiException.forbidden("Only an admin of all cities can see platform totals");
    }

    /** For queries: returns the list to filter by, or null for no filter. */
    public List<Long> cityFilter() {
        Set<Long> allowed = allowedCityIds();
        return allowed == null ? null : (allowed.isEmpty() ? List.of(-1L) : List.copyOf(allowed));
    }

    /** For repository queries with ":allCities = true or ... in :cities": the city list, never null or empty. */
    public List<Long> queryCities() {
        List<Long> f = cityFilter();
        return f == null ? List.of(-1L) : f;
    }
}
