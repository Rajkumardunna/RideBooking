package com.ridebokking.bus;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ridebokking.IntegrationTestBase;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Bus From / To search lists every town and village in India, not only the cities set up in Admin. */
class BusPlaceSearchIT extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void anyVillageInIndiaCanBeFoundEvenWithoutBuses() throws Exception {
        var r = get("/api/public/bus/places?q=pothavaram", null).andExpect(status().isOk());
        List<String> kinds = read(r, "$[*].kind");
        List<String> districts = read(r, "$[*].district");
        assertTrue(kinds.contains("VILLAGE"), "LGD villages are listed: " + kinds);
        assertTrue(districts.contains("Polavaram") && districts.contains("East Godavari"), "same name in many districts, each listed: " + districts);
        r.andExpect(jsonPath("$[0].name").value("Pothavaram")).andExpect(jsonPath("$[0].cityId").doesNotExist())
                .andExpect(jsonPath("$[0].busesRun").value(false));
        // a word after the name narrows it to a mandal / district / state
        List<String> narrowed = read(get("/api/public/bus/places?q=pothavaram,nallajerla", null).andExpect(status().isOk()), "$[*].subDistrict");
        assertEquals(List.of("Nallajerla"), narrowed);
        // towns from the all-India list too
        get("/api/public/bus/places?q=amalapuram", null).andExpect(jsonPath("$[?(@.kind=='TOWN')].name").value(org.hamcrest.Matchers.hasItem("Amalapuram")));
        // fewer than 2 letters, or letters no place starts with: nothing, no error
        get("/api/public/bus/places?q=p", null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        get("/api/public/bus/places?q=zzqqxx", null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        get("/api/public/bus/places?q=..--", null).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        get("/api/public/bus/places?q=pothavaram&limit=3", null).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void citiesWithBusRoutesComeFirstAndHaveTheirId() throws Exception {
        Map<String, Object> route = jdbc.queryForMap("select r.from_city_id id, c.name from bus_routes r join cities c on c.id = r.from_city_id where r.active = true order by r.id limit 1");
        String name = (String) route.get("name");
        long id = ((Number) route.get("id")).longValue();
        var r = get("/api/public/bus/places?q=" + name.substring(0, 3), null).andExpect(status().isOk());
        r.andExpect(jsonPath("$[0].cityId").value(id)).andExpect(jsonPath("$[0].kind").value("CITY")).andExpect(jsonPath("$[0].busesRun").value(true));
    }

    @Test
    void aPlaceAnOperatorAddedIsListedOnceWithItsCityId() throws Exception {
        jdbc.update("""
            insert into cities (name, state, country, district, sub_district, code, latitude, longitude, default_language, popular, active,
                                bus_enabled, friendly_ride_enabled, local_ride_enabled, created_at)
            values ('Pothavaram', 'Andhra Pradesh', 'India', 'Polavaram', 'Devipatnam', 'POTHTST', 17.2, 81.6, 'en', false, true, true, false, false, now())""");
        try {
            Long cityId = jdbc.queryForObject("select id from cities where code = 'POTHTST'", Long.class);
            var r = get("/api/public/bus/places?q=pothavaram", null).andExpect(status().isOk());
            List<Object> ids = read(r, "$[?(@.district=='Polavaram')].cityId");
            assertEquals(1, ids.size(), "the LGD village and the RideBooking city are the same place: listed once");
            assertEquals(cityId.intValue(), ((Number) ids.get(0)).intValue());
            r.andExpect(jsonPath("$[0].cityId").value(cityId));
            // no bus runs there: the search answers with an empty list, which the app and website show as "No buses found"
            String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1).toString();
            Long other = jdbc.queryForObject("select id from cities where active = true and id <> ? order by id limit 1", Long.class, cityId);
            postJson("/api/public/bus/search", null, Map.of("fromCityId", cityId, "toCityId", other, "date", day))
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        } finally {
            jdbc.update("delete from cities where code = 'POTHTST'");
        }
    }
}
