package com.ridebokking.ride;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Guest mode: public read-only endpoints work without a token; anything personal or booking still needs login. */
class PublicGuestAccessIT extends RideITBase {

    @Test
    void guestCanBrowseButNotBook() throws Exception {
        String date = LocalDate.now().plusDays(1).toString();
        get("/api/public/friendlyride/search?fromCityId=" + city("HYD").getId() + "&toCityId=" + city("VJA").getId() + "&date=" + date, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        postJson("/api/public/localride/estimate", null, Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50))
                .andExpect(status().isOk());
        postJson("/api/public/localride/estimate", null, Map.of("pickupLat", 17.40)).andExpect(status().isBadRequest());
        get("/api/public/bus/popular-routes", null).andExpect(status().isOk());
        get("/api/public/cities", null).andExpect(status().isOk());

        // Protected: booking, personal lists, account, admin, operator
        postJson("/api/localride/rides", null, Map.of("vehicleType", "BIKE", "pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50))
                .andExpect(status().isUnauthorized());
        get("/api/friendlyride/search?fromCityId=1&toCityId=2&date=" + date, null).andExpect(status().isUnauthorized());
        get("/api/bus/bookings", null).andExpect(status().isUnauthorized());
        get("/api/me", null).andExpect(status().isUnauthorized());
        get("/api/admin/users", null).andExpect(status().isUnauthorized());
        get("/api/operator/me", null).andExpect(status().isUnauthorized());
    }
}
