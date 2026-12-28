package com.ridebokking.geo;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The road line for the map, against a small stand-in for the OSRM server; and the names of bus facilities. */
class RouteLineIT extends IntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SettingsService settings;
    private HttpServer osrm;
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final AtomicInteger answer = new AtomicInteger(200);

    @BeforeEach
    void startServer() throws Exception {
        osrm = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        osrm.createContext("/", x -> {
            asked.add(x.getRequestURI().toString());
            byte[] body = "{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[78.40,17.49],[78.41,17.50],[78.42,17.49]]}}]}".getBytes();
            x.sendResponseHeaders(answer.get(), body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        osrm.start();
        set("maps.route.url", "http://127.0.0.1:" + osrm.getAddress().getPort() + "/car");
    }

    @AfterEach
    void stopServer() {
        osrm.stop(0);
        set("maps.route.url", RouteLineService.DEFAULT_URL);
        set("maps.route.enabled", "true");
    }

    private void set(String key, String value) {
        jdbc.update("update system_settings set value = ? where setting_key = ?", value, key);
        settings.clearCache();
    }

    private static final String ROUTE = "/api/public/places/route?fromLat=17.49&fromLng=78.40&toLat=17.49&toLng=78.42";

    @Test
    void theLineFollowsTheRoadAndIsAskedOnlyOnce() throws Exception {
        for (int i = 0; i < 2; i++) {
            get(ROUTE, null).andExpect(status().isOk()).andExpect(jsonPath("$.points.length()").value(3))
                    .andExpect(jsonPath("$.points[1][0]").value(17.5)).andExpect(jsonPath("$.points[1][1]").value(78.41));
        }
        assertEquals(List.of("/car/route/v1/driving/78.4000,17.4900;78.4200,17.4900?overview=full&geometries=geojson&steps=false"), asked);
    }

    @Test
    void noLineWhenOffAbroadFarOrUnavailable() throws Exception {
        answer.set(503);
        get(ROUTE, null).andExpect(status().isOk()).andExpect(jsonPath("$.points.length()").value(0));
        assertEquals(1, asked.size());
        get("/api/public/places/route?fromLat=0&fromLng=20&toLat=17.49&toLng=78.42", null).andExpect(jsonPath("$.points.length()").value(0));
        get("/api/public/places/route?fromLat=28.6&fromLng=77.2&toLat=17.49&toLng=78.42", null).andExpect(jsonPath("$.points.length()").value(0));
        set("maps.route.enabled", "false");
        get(ROUTE, null).andExpect(jsonPath("$.points.length()").value(0));
        assertEquals(1, asked.size());
        // The failure was not remembered
        answer.set(200);
        set("maps.route.enabled", "true");
        get(ROUTE, null).andExpect(jsonPath("$.points.length()").value(3));
    }

    @Test
    void superAdminNamesTheBusFacilities() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        String url = "/api/admin/settings/bus.amenity.labels";
        String old = settings.getString("bus.amenity.labels", "");
        get("/api/public/app-config", null).andExpect(jsonPath("$.amenityLabels.READING_LIGHT").value("Reading light"))
                .andExpect(jsonPath("$.amenityLabels.length()").value(9));
        try {
            putJson(url, admin, Map.of("value", "READING_LIGHT=Night lamp", "reason", "test")).andExpect(status().isOk());
            get("/api/public/app-config", null).andExpect(jsonPath("$.amenityLabels.READING_LIGHT").value("Night lamp"))
                    .andExpect(jsonPath("$.amenityLabels.WIFI").value("Wi-Fi"));
            putJson(url, admin, Map.of("value", "POOL=Swimming pool", "reason", "test")).andExpect(status().isBadRequest());
            putJson("/api/admin/settings/maps.route.url", admin, Map.of("value", "http://10.0.0.1/x", "reason", "test")).andExpect(status().isBadRequest());
            putJson("/api/admin/settings/bus.trip.complete_after_minutes", admin, Map.of("value", "-5", "reason", "test")).andExpect(status().isBadRequest());
        } finally {
            set("bus.amenity.labels", old);
        }
    }
}
