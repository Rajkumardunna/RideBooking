package com.ridebokking.geo;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Address search, saved places, next-available bus date, fare rates and phone (Wi-Fi) access to the websites. */
class PlacesAndAccessIT extends IntegrationTestBase {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void aStopSavedWithALocationOutsideIndiaIsNeverSuggested() throws Exception {
        // DEV had a stop "KPHB" saved at 0, 20 (Africa): it came first for "kphb", so the drop landed abroad
        // and LocalRide said the drop was outside the city.
        Long route = jdbc.queryForObject("select r.id from bus_routes r where r.active = true order by r.id limit 1", Long.class);
        Long city = jdbc.queryForObject("select city_id from route_stops where route_id = ? limit 1", Long.class, route);
        jdbc.update("insert into route_stops (route_id, city_id, name, address, latitude, longitude, stop_type) values (?, ?, 'Zqxw Bad Stop', 'test', 0, 20, 'DROPPING')", route, city);
        jdbc.update("insert into route_stops (route_id, city_id, name, address, latitude, longitude, stop_type) values (?, ?, 'Zqxw Good Stop', 'test', 17.4939, 78.4008, 'DROPPING')", route, city);
        try {
            List<String> names = read(get("/api/public/places/search?q=zqxw", null).andExpect(status().isOk()), "$[*].name");
            assertEquals(List.of("Zqxw Good Stop"), names);
        } finally {
            jdbc.update("delete from route_stops where name like 'Zqxw%'");
        }
    }

    @Test
    void anOperatorCannotSaveAStopOutsideIndia() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        List<Long> ids = jdbc.queryForList("select id from cities where active = true order by id limit 2", Long.class);
        Map<String, Object> bad = new java.util.HashMap<>(Map.of("name", "KPHB", "latitude", 0, "longitude", 20, "stopType", "DROPPING", "minutesFromStart", 60));
        Map<String, Object> board = Map.of("name", "Start", "stopType", "BOARDING", "minutesFromStart", 0);
        postJson("/api/operator/routes", owner, Map.of("fromCityId", ids.get(0), "toCityId", ids.get(1), "distanceKm", 100,
                "durationMinutes", 120, "stops", List.of(board, bad)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_LOCATION"));
    }

    @Test
    void addressSearchFindsKnownPlacesWithoutTheInternet() throws Exception {
        var r = get("/api/public/places/search?q=benz&lat=16.5&lng=80.64", null).andExpect(status().isOk());
        List<String> names = read(r, "$[*].name");
        assertTrue(names.contains("Benz Circle"), "bus boarding points are searchable: " + names);
        assertEquals("Benz Circle", names.get(0), "the best name match comes first");
        assertEquals(names.size(), new java.util.HashSet<>(names).size(), "stops shared by many routes are listed once");
        get("/api/public/places/search?q=hyder", null).andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Hyderabad"));
        get("/api/public/places/search?q=a", null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        // a map point always gets a readable label, even offline
        get("/api/public/places/reverse?lat=16.4995&lng=80.6561", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Near Benz Circle"));
        get("/api/public/places/reverse?lat=95&lng=80", null).andExpect(status().isBadRequest());
        get("/api/public/places/info", null).andExpect(jsonPath("$.onlineSearch").value(false));
    }

    @Test
    void savedPlacesBelongToTheirOwner() throws Exception {
        String a = login(TestAccounts.CUSTOMER_MALE);
        String b = login(TestAccounts.CUSTOMER_FEMALE);
        get("/api/me/places", null).andExpect(status().isUnauthorized());
        long id = readLong(postJson("/api/me/places", a, Map.of("label", "Home", "address", "Ameerpet, Hyderabad", "latitude", 17.4375, "longitude", 78.4482))
                .andExpect(status().isOk()), "$.id");
        postJson("/api/me/places", a, Map.of("label", "", "address", "x", "latitude", 17.4, "longitude", 78.4)).andExpect(status().isBadRequest());
        postJson("/api/me/places", a, Map.of("label", "Bad", "address", "x", "latitude", 120, "longitude", 78.4)).andExpect(status().isBadRequest());
        get("/api/me/places", a).andExpect(jsonPath("$[?(@.id==" + id + ")].label").value("Home"));
        get("/api/me/places", b).andExpect(jsonPath("$[?(@.id==" + id + ")]").isEmpty());
        putJson("/api/me/places/" + id, b, Map.of("label", "Mine", "address", "x", "latitude", 17.4, "longitude", 78.4)).andExpect(status().isNotFound());
        deleteJson("/api/me/places/" + id, b, null).andExpect(status().isNotFound());
        putJson("/api/me/places/" + id, a, Map.of("label", "Home", "address", "Ameerpet Metro, Hyderabad", "latitude", 17.4375, "longitude", 78.4482))
                .andExpect(status().isOk()).andExpect(jsonPath("$.address").value("Ameerpet Metro, Hyderabad"));
        deleteJson("/api/me/places/" + id, a, null).andExpect(status().isOk());
        get("/api/me/places", a).andExpect(jsonPath("$[?(@.id==" + id + ")]").isEmpty());
    }

    @Test
    void emptyBusSearchCanPointToTheNextDayWithBuses() throws Exception {
        List<Integer> hydIds = read(get("/api/public/cities", null), "$[?(@.code=='HYD')].id");
        List<Integer> vjaIds = read(get("/api/public/cities", null), "$[?(@.code=='VJA')].id");
        assertFalse(hydIds.isEmpty());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        var r = get("/api/public/bus/next-available?fromCityId=" + hydIds.get(0) + "&toCityId=" + vjaIds.get(0) + "&date=" + today, null)
                .andExpect(status().isOk());
        String date = read(r, "$.date");
        assertTrue(LocalDate.parse(date).isAfter(today), "next available day is after the searched day");
        assertTrue(readLong(r, "$.trips") > 0);
        // a route with no buses at all gives an empty answer, not an error
        List<Integer> delIds = read(get("/api/public/cities", null), "$[?(@.code=='DEL')].id");
        get("/api/public/bus/next-available?fromCityId=" + delIds.get(0) + "&toCityId=" + hydIds.get(0), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.date").doesNotExist());
    }

    @Test
    void fareEstimateShowsTheConfiguredRates() throws Exception {
        postJson("/api/public/localride/estimate", null, Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.options[0].rates.baseFare").exists())
                .andExpect(jsonPath("$.options[0].rates.perKm").exists())
                .andExpect(jsonPath("$.options[0].rates.minimumFare").exists());
    }

    @Test
    void websitesOpenFromAPhoneOnTheSameWifiInTestingOnly() throws Exception {
        mvc.perform(options("/api/public/cities").header("Origin", "http://192.168.29.26:5175").header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://192.168.29.26:5175"));
        mvc.perform(options("/api/public/cities").header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk());
        mvc.perform(options("/api/public/cities").header("Origin", "https://evil.example.com").header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }
}
