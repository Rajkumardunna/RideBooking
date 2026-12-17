package com.ridebokking.geo;

import com.ridebokking.bus.domain.RouteStop;
import com.ridebokking.bus.domain.BusRoute;
import com.ridebokking.bus.repo.BusRepositories.RouteRepository;
import com.ridebokking.bus.repo.BusRepositories.StopRepository;
import com.ridebokking.common.GeoUtils;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Address search for pickup and drop points.
 * 1. Places RideBooking already knows (cities and bus boarding/dropping points) – always available, offline.
 *    Places whose saved location is outside India are skipped (a wrong location must never be offered).
 * 2. OpenStreetMap Nominatim (free, no key) when rb.geocoding.provider=nominatim. Its usage policy allows at most
 *    one request per second and asks for caching and a clear User-Agent; this class does both. A Live service with
 *    many users needs its own Nominatim server or a paid geocoding provider (needs the owner's approval).
 */
@Service
public class PlaceService {
    private static final Logger log = LoggerFactory.getLogger(PlaceService.class);

    public record Place(String name, String address, double lat, double lng, String source) {}

    private final GeoRepositories.CityRepository cities;
    private final StopRepository stops;
    private final RouteRepository routes;
    private final String provider;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private long lastCallAt = 0;

    private record CacheEntry(long at, Object value) {}

    public PlaceService(GeoRepositories.CityRepository cities, StopRepository stops, RouteRepository routes,
                        @Value("${rb.geocoding.provider:none}") String provider,
                        @Value("${rb.geocoding.url:https://nominatim.openstreetmap.org}") String baseUrl) {
        this.cities = cities;
        this.stops = stops;
        this.routes = routes;
        this.provider = provider == null ? "none" : provider.trim().toLowerCase(Locale.ROOT);
        this.baseUrl = baseUrl;
    }

    public boolean onlineSearchEnabled() { return "nominatim".equals(provider); }

    /** Search by text. lat/lng (optional) put nearby results first. */
    public List<Place> search(String q, Double lat, Double lng, String lang) {
        String query = q == null ? "" : q.trim();
        if (query.length() < 2) return List.of();
        if (query.length() > 120) query = query.substring(0, 120);
        List<Place> out = new ArrayList<>(local(query));
        if (onlineSearchEnabled()) {
            for (Place p : nominatimSearch(query, lat, lng, lang)) {
                boolean dup = out.stream().anyMatch(x -> GeoUtils.distanceKm(x.lat(), x.lng(), p.lat(), p.lng()) < 0.05);
                if (!dup) out.add(p);
            }
        }
        // Best name match first (name starts with the text, then contains it, then only the address does),
        // then places RideBooking knows, then the nearest.
        String needle = query.toLowerCase(Locale.ROOT);
        Comparator<Place> order = Comparator.comparingInt((Place p) -> matchRank(p, needle))
                .thenComparingInt(p -> "RIDEBOKKING".equals(p.source()) ? 0 : 1);
        if (lat != null && lng != null) order = order.thenComparingDouble(p -> GeoUtils.distanceKm(lat, lng, p.lat(), p.lng()));
        out.sort(order);
        return out.size() > 12 ? new ArrayList<>(out.subList(0, 12)) : out;
    }

    /** A readable address for a map point (current location or a tapped point). Never fails: falls back to coordinates. */
    public Place reverse(double lat, double lng, String lang) {
        if (onlineSearchEnabled()) {
            String key = String.format(Locale.ROOT, "rev|%.4f|%.4f|%s", lat, lng, lang);
            Object cached = cached(key);
            if (cached instanceof Place p) return p;
            String url = baseUrl + "/reverse?format=jsonv2&zoom=17&addressdetails=0&lat=" + lat + "&lon=" + lng
                    + "&accept-language=" + enc(lang == null ? "en" : lang);
            Object body = fetch(url);
            if (body instanceof Map<?, ?> m && m.get("display_name") != null) {
                Place p = new Place(shortName(m), String.valueOf(m.get("display_name")), lat, lng, "OPENSTREETMAP");
                cache.put(key, new CacheEntry(System.currentTimeMillis(), p));
                return p;
            }
        }
        // Offline: nearest known place within 1 km, else the coordinates.
        Place near = local("").stream().filter(p -> GeoUtils.distanceKm(lat, lng, p.lat(), p.lng()) < 1.0)
                .min(Comparator.comparingDouble(p -> GeoUtils.distanceKm(lat, lng, p.lat(), p.lng()))).orElse(null);
        if (near != null) return new Place("Near " + near.name(), near.address(), lat, lng, "RIDEBOKKING");
        String c = String.format(Locale.ROOT, "%.5f, %.5f", lat, lng);
        return new Place(c, c, lat, lng, "COORDINATES");
    }

    static int matchRank(Place p, String needle) {
        String name = p.name().toLowerCase(Locale.ROOT);
        if (name.startsWith(needle)) return 0;
        if (name.contains(" " + needle) || name.contains(needle)) return 1;
        return 2;
    }

    // ------------------------------------------------------------------ local places

    List<Place> local(String q) {
        String needle = q.toLowerCase(Locale.ROOT);
        List<Place> out = new ArrayList<>();
        Map<Long, String> cityNames = new HashMap<>();
        for (City c : cities.findByActiveTrueOrderByNameAsc()) {
            cityNames.put(c.getId(), c.getName());
            if (!GeoUtils.inIndia(c.getLatitude() == null ? null : c.getLatitude().doubleValue(), c.getLongitude() == null ? null : c.getLongitude().doubleValue())) continue;
            if (needle.isEmpty() || c.getName().toLowerCase(Locale.ROOT).contains(needle)) {
                out.add(new Place(c.getName(), c.getName() + ", " + c.getState(), c.getLatitude().doubleValue(), c.getLongitude().doubleValue(), "RIDEBOKKING"));
            }
        }
        // Many routes share a stop: keep one entry per point (within 50 m), with the shortest name.
        // Only stops of routes that are switched on (a route the operator turned off is not suggested).
        Set<Long> activeRoutes = new HashSet<>();
        for (BusRoute r : routes.findByActiveTrue()) activeRoutes.add(r.getId());
        List<RouteStop> all = new ArrayList<>(stops.findAll());
        all.removeIf(s -> !activeRoutes.contains(s.getRouteId()));
        all.sort(Comparator.comparingInt((RouteStop s) -> s.getName() == null ? Integer.MAX_VALUE : s.getName().length()));
        List<Place> stopsOut = new ArrayList<>();
        for (RouteStop s : all) {
            // A stop saved with a wrong location (outside India, e.g. 0, 20) is never suggested: it sent riders abroad.
            if (!GeoUtils.inIndia(s.getLatitude(), s.getLongitude()) || s.getName() == null) continue;
            String city = cityNames.getOrDefault(s.getCityId(), "");
            String hay = (s.getName() + " " + Objects.toString(s.getAddress(), "") + " " + city).toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !hay.contains(needle)) continue;
            if (stopsOut.stream().anyMatch(x -> GeoUtils.distanceKm(x.lat(), x.lng(), s.getLatitude(), s.getLongitude()) < 0.05)) continue;
            String addr = s.getAddress() == null || s.getAddress().isBlank() ? city : s.getAddress() + ", " + city;
            stopsOut.add(new Place(s.getName(), addr, s.getLatitude(), s.getLongitude(), "RIDEBOKKING"));
        }
        out.addAll(stopsOut);
        return out;
    }

    // ------------------------------------------------------------------ OpenStreetMap Nominatim

    private List<Place> nominatimSearch(String q, Double lat, Double lng, String lang) {
        String key = String.format(Locale.ROOT, "q|%s|%s|%s", q.toLowerCase(Locale.ROOT), lang,
                lat == null ? "-" : String.format(Locale.ROOT, "%.1f,%.1f", lat, lng));
        Object cached = cached(key);
        if (cached instanceof List<?> l) {
            @SuppressWarnings("unchecked") List<Place> places = (List<Place>) l;
            return places;
        }
        StringBuilder url = new StringBuilder(baseUrl).append("/search?format=jsonv2&limit=8&countrycodes=in&q=").append(enc(q))
                .append("&accept-language=").append(enc(lang == null ? "en" : lang));
        if (lat != null && lng != null) {
            url.append(String.format(Locale.ROOT, "&viewbox=%.4f,%.4f,%.4f,%.4f", lng - 0.4, lat + 0.4, lng + 0.4, lat - 0.4));
        }
        Object body = fetch(url.toString());
        List<Place> out = new ArrayList<>();
        if (body instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) continue;
                try {
                    double plat = Double.parseDouble(String.valueOf(m.get("lat")));
                    double plng = Double.parseDouble(String.valueOf(m.get("lon")));
                    out.add(new Place(shortName(m), String.valueOf(m.get("display_name")), plat, plng, "OPENSTREETMAP"));
                } catch (NumberFormatException ignored) {
                    // skip a malformed row
                }
            }
            cache.put(key, new CacheEntry(System.currentTimeMillis(), out));
        }
        return out;
    }

    private static String shortName(Map<?, ?> m) {
        Object name = m.get("name");
        String display = String.valueOf(m.get("display_name"));
        if (name != null && !String.valueOf(name).isBlank()) return String.valueOf(name);
        int comma = display.indexOf(',');
        return comma > 0 ? display.substring(0, comma) : display;
    }

    private Object cached(String key) {
        CacheEntry e = cache.get(key);
        if (e == null) return null;
        if (System.currentTimeMillis() - e.at() > Duration.ofHours(24).toMillis()) {
            cache.remove(key);
            return null;
        }
        return e.value();
    }

    /** One request at a time, at most one per second (Nominatim policy). Returns null when the service is unavailable. */
    private synchronized Object fetch(String url) {
        if (cache.size() > 2000) cache.clear();
        long wait = lastCallAt + 1100 - System.currentTimeMillis();
        try {
            if (wait > 0) Thread.sleep(wait);
            lastCallAt = System.currentTimeMillis();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
                    .header("User-Agent", "RideBooking-Testing/0.1 (testing build; low volume)")
                    .header("Accept", "application/json").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                log.warn("Address search service answered {}", res.statusCode());
                return null;
            }
            return json.readValue(res.body(), Object.class);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("Address search service not reachable: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
