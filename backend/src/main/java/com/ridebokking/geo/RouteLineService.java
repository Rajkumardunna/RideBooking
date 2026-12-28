package com.ridebokking.geo;

import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.settings.SettingsService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * The road line between two points, for drawing on the map only (fares keep using their own distance rule).
 * Asks an OSRM server set by Super Admin (maps.route.url). An empty answer means "draw a straight line".
 */
@Service
public class RouteLineService {
    private static final Logger log = LoggerFactory.getLogger(RouteLineService.class);
    static final String DEFAULT_URL = "https://routing.openstreetmap.de/routed-car";
    /** LocalRide is a ride inside one city; longer lines are not looked up. */
    private static final double MAX_KM = 150;
    private static final int MAX_CACHED = 1000;
    private static final long CACHE_MS = Duration.ofHours(24).toMillis();
    /** The public server allows one request per second. */
    private static final long GAP_MS = 1100;
    private static final long MAX_WAIT_MS = 3000;

    /** points = [latitude, longitude] pairs, first at the pickup and last at the drop. */
    public record RouteLine(List<double[]> points) {
        static final RouteLine NONE = new RouteLine(List.of());
    }

    private record Cached(long at, RouteLine line) {}

    private final SettingsService settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final ReentrantLock turn = new ReentrantLock(true);
    private long lastCallAt = 0;

    public RouteLineService(SettingsService settings) { this.settings = settings; }

    public RouteLine between(double fromLat, double fromLng, double toLat, double toLng) {
        if (!settings.getBool("maps.route.enabled", true)) return RouteLine.NONE;
        if (!GeoUtils.inIndia(fromLat, fromLng) || !GeoUtils.inIndia(toLat, toLng)) return RouteLine.NONE;
        if (GeoUtils.distanceKm(fromLat, fromLng, toLat, toLng) > MAX_KM) return RouteLine.NONE;
        String base = settings.getString("maps.route.url", DEFAULT_URL).trim().replaceAll("/+$", "");
        // 4 decimals (about 11 m): close enough for a line, and the exact spot is not sent out.
        String path = String.format(Locale.ROOT, "%.4f,%.4f;%.4f,%.4f", fromLng, fromLat, toLng, toLat);
        String key = base + "|" + path;
        RouteLine known = cached(key);
        if (known != null) return known;
        try {
            if (!turn.tryLock(MAX_WAIT_MS, TimeUnit.MILLISECONDS)) return RouteLine.NONE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RouteLine.NONE;
        }
        try {
            known = cached(key); // the request before this one may have asked for the same line
            if (known != null) return known;
            RouteLine line = fetch(base + "/route/v1/driving/" + path + "?overview=full&geometries=geojson&steps=false");
            if (line == null) return RouteLine.NONE; // not remembered, so the next request tries again
            if (cache.size() >= MAX_CACHED) cache.clear();
            cache.put(key, new Cached(System.currentTimeMillis(), line));
            return line;
        } finally {
            turn.unlock();
        }
    }

    private RouteLine cached(String key) {
        Cached c = cache.get(key);
        if (c == null) return null;
        if (System.currentTimeMillis() - c.at() > CACHE_MS) {
            cache.remove(key);
            return null;
        }
        return c.line();
    }

    /** Null when the server cannot be reached; an empty line when it knows no road between the points. */
    private RouteLine fetch(String url) {
        try {
            long wait = lastCallAt + GAP_MS - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            lastCallAt = System.currentTimeMillis();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
                    .header("User-Agent", "ride-map-route/1.0 (low volume)").header("Accept", "application/json").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 400) return RouteLine.NONE; // OSRM: NoRoute / NoSegment
            if (res.statusCode() != 200) {
                log.warn("Route server answered {}", res.statusCode());
                return null;
            }
            List<double[]> points = new ArrayList<>();
            for (var c : json.readTree(res.body()).path("routes").path(0).path("geometry").path("coordinates")) {
                points.add(new double[] {c.path(1).asDouble(), c.path(0).asDouble()});
            }
            return points.size() < 2 ? RouteLine.NONE : new RouteLine(points);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("Route server not available: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
