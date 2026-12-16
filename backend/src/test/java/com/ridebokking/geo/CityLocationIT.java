package com.ridebokking.geo;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Cities carry Country > State > District (V12); older clients that send no country/district keep working. */
class CityLocationIT extends IntegrationTestBase {

    private static Map<String, Object> city(String name, String code) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name); m.put("state", "Telangana"); m.put("code", code);
        m.put("latitude", 17.9689); m.put("longitude", 79.5941); m.put("reason", "pilot expansion");
        return m;
    }

    @Test
    void cityKeepsCountryAndDistrict() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        Map<String, Object> body = city("Warangal", "WGLT");
        body.put("country", "India"); body.put("district", "Hanumakonda");
        long id = readLong(postJson("/api/admin/cities", admin, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.country").value("India"))
                .andExpect(jsonPath("$.district").value("Hanumakonda")), "$.id");

        // An older client (no country/district in the request) does not wipe them.
        putJson("/api/admin/cities/" + id, admin, city("Warangal", "WGLT")).andExpect(status().isOk())
                .andExpect(jsonPath("$.country").value("India"))
                .andExpect(jsonPath("$.district").value("Hanumakonda"));

        // An empty district clears it; a too-long one is refused.
        Map<String, Object> clear = city("Warangal", "WGLT"); clear.put("district", "");
        putJson("/api/admin/cities/" + id, admin, clear).andExpect(status().isOk()).andExpect(jsonPath("$.district").doesNotExist());
        Map<String, Object> tooLong = city("Warangal", "WGLT"); tooLong.put("district", "x".repeat(81));
        putJson("/api/admin/cities/" + id, admin, tooLong).andExpect(status().isBadRequest());
    }

    @Test
    void cityKeepsMandalAndVillage() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        Map<String, Object> body = city("Elkathurthy", "ELKT");
        body.put("district", "Hanumakonda"); body.put("subDistrict", "Elkathurthy"); body.put("village", "Elkathurthy");
        long id = readLong(postJson("/api/admin/cities", admin, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.subDistrict").value("Elkathurthy"))
                .andExpect(jsonPath("$.village").value("Elkathurthy")), "$.id");

        // An older client (no mandal/village in the request) does not wipe them.
        putJson("/api/admin/cities/" + id, admin, city("Elkathurthy", "ELKT")).andExpect(status().isOk())
                .andExpect(jsonPath("$.subDistrict").value("Elkathurthy"))
                .andExpect(jsonPath("$.village").value("Elkathurthy"));

        // Empty values clear them; a too-long village is refused.
        Map<String, Object> clear = city("Elkathurthy", "ELKT"); clear.put("subDistrict", ""); clear.put("village", "");
        putJson("/api/admin/cities/" + id, admin, clear).andExpect(status().isOk())
                .andExpect(jsonPath("$.subDistrict").doesNotExist()).andExpect(jsonPath("$.village").doesNotExist());
        Map<String, Object> tooLong = city("Elkathurthy", "ELKT"); tooLong.put("village", "x".repeat(121));
        putJson("/api/admin/cities/" + id, admin, tooLong).andExpect(status().isBadRequest());
    }

    @Test
    void existingCitiesDefaultToIndia() throws Exception {
        get("/api/public/cities", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='HYD')].country").value("India"))
                .andExpect(jsonPath("$[?(@.code=='VJA')].state").value("Andhra Pradesh"));
    }
}
