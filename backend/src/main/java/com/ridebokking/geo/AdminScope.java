package com.ridebokking.geo;

import com.ridebokking.common.ApiException;
import com.ridebokking.geo.GeoRepositories.AdminCityScopeRepository;
import com.ridebokking.security.AuthUser;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.user.Role;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * City Admin rule: a City Admin can only see and change data of their assigned cities.
 * Super Admin and Support Admin see all cities.
 * Every admin service that returns city data must call allowedCityIds() or checkCity().
 */
@Component
public class AdminScope {

    private final AdminCityScopeRepository scopes;

    public AdminScope(AdminCityScopeRepository scopes) {
        this.scopes = scopes;
    }

    /** null means "all cities". An empty set means "no cities". */
    public Set<Long> allowedCityIds() {
        AuthUser u = CurrentUser.require();
        if (u.has(Role.SUPER_ADMIN) || u.has(Role.SUPPORT_ADMIN)) return null;
        if (u.has(Role.CITY_ADMIN)) return Set.copyOf(scopes.cityIdsFor(u.id()));
        return Set.of();
    }

    public void checkCity(Long cityId) {
        Set<Long> allowed = allowedCityIds();
        if (allowed != null && (cityId == null || !allowed.contains(cityId))) {
            throw ApiException.forbidden("This city is not assigned to you");
        }
    }

    /** For queries: returns the list to filter by, or null for no filter. */
    public List<Long> cityFilter() {
        Set<Long> allowed = allowedCityIds();
        return allowed == null ? null : (allowed.isEmpty() ? List.of(-1L) : List.copyOf(allowed));
    }
}
