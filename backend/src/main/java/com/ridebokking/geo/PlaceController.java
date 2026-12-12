package com.ridebokking.geo;

import com.ridebokking.common.ApiException;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** Address search for LocalRide and FriendlyRide (works without login, like browsing fares). */
@RestController
@RequestMapping("/api/public/places")
public class PlaceController {
    private final PlaceService places;

    public PlaceController(PlaceService places) { this.places = places; }

    @GetMapping("/search")
    public List<PlaceService.Place> search(@RequestParam String q, @RequestParam(required = false) Double lat,
                                           @RequestParam(required = false) Double lng, @RequestParam(defaultValue = "en") String lang) {
        return places.search(q, lat, lng, lang);
    }

    @GetMapping("/reverse")
    public PlaceService.Place reverse(@RequestParam double lat, @RequestParam double lng, @RequestParam(defaultValue = "en") String lang) {
        if (lat < -90 || lat > 90 || lng < -180 || lng > 180) throw ApiException.badRequest("INVALID_LOCATION", "Invalid location");
        return places.reverse(lat, lng, lang);
    }

    /** Tells the apps whether typed addresses are searched online or only among known places. */
    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of("onlineSearch", places.onlineSearchEnabled(), "attribution", places.onlineSearchEnabled() ? "© OpenStreetMap contributors" : "");
    }
}
