package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusRoute;
import com.ridebokking.bus.repo.BusRepositories.RouteRepository;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Service;

/**
 * Bus From / To search over every place in India, typed a few letters at a time.
 *
 * <p>Two sources, merged: RideBooking cities (Admin &gt; Cities and the places bus operators add to their routes; these have
 * an id, so buses can run from them) and the official all-India list of towns and villages (LGD village lists and the
 * town list the admin portal already uses, built into the backend by scripts/build-place-index.py). A town or village that is
 * not yet a RideBooking city can still be chosen; the search then simply finds no buses.
 *
 * <p>The all-India list is split into small files by the first two letters of the name and read only when someone types
 * those letters; a few recently used files are kept in memory, so the backend's memory use stays small.
 */
@Service
public class BusPlaceSearch {

    /** One suggestion. cityId is set for RideBooking cities only; busesRun says a bus route starts or ends there. */
    public record PlaceOption(Long cityId, String name, String subDistrict, String district, String state, String kind, boolean busesRun) {}

    public static final String CITY = "CITY", TOWN = "TOWN", VILLAGE = "VILLAGE";
    private static final int MAX_LIMIT = 50, CACHED_FILES = 6;

    private final CityRepository cities;
    private final RouteRepository routes;
    private final Map<String, Shard> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Shard> e) { return size() > CACHED_FILES; }
    };

    public BusPlaceSearch(CityRepository cities, RouteRepository routes) {
        this.cities = cities;
        this.routes = routes;
    }

    /** Letters and digits only, lower case: "Ponnuru (Rural)" and "ponnuru rural" are the same key. */
    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{Alnum}]", "");
    }

    public List<PlaceOption> search(String q, String preferState, int limit) {
        String query = q == null ? "" : q.trim();
        String key = norm(query);
        if (key.length() < 2) return List.of();
        int max = Math.max(1, Math.min(limit, MAX_LIMIT));
        String[] words = query.toLowerCase(Locale.ROOT).split("[\\s,]+");
        // "pothavaram khammam": the first word is the name, the rest must appear in mandal / district / state
        String firstWord = norm(words[0]);
        List<String> extra = words.length > 1 ? Arrays.stream(words).skip(1).map(BusPlaceSearch::norm).filter(w -> !w.isEmpty()).toList() : List.of();

        Set<Long> served = new HashSet<>();
        for (BusRoute r : routes.findByActiveTrue()) {
            served.add(r.getFromCityId());
            served.add(r.getToCityId());
        }
        List<Hit> hits = new ArrayList<>();
        Set<String> cityKeys = new HashSet<>();
        for (City c : cities.findByActiveTrueOrderByNameAsc()) {
            if (!c.isBusEnabled()) continue; // buses turned off there: it is listed like any other village below
            String n = norm(c.getName());
            boolean full = n.startsWith(key);
            boolean split = !full && !extra.isEmpty() && n.startsWith(firstWord) && allIn(extra, c.getSubDistrict(), c.getDistrict(), c.getState(), c.getVillage());
            cityKeys.add(n + "|" + norm(c.getState()));
            cityKeys.add(n + "|" + norm(c.getState()) + "|" + norm(c.getDistrict()));
            if (!full && !split) continue;
            hits.add(new Hit(new PlaceOption(c.getId(), c.getName(), c.getSubDistrict(), c.getDistrict(), c.getState(), CITY, served.contains(c.getId())),
                    n, n.equals(key) || (split && n.equals(firstWord))));
        }
        addIndexHits(hits, cityKeys, key, s -> true);
        if (!extra.isEmpty() && !firstWord.equals(key)) {
            addIndexHits(hits, cityKeys, firstWord, p -> allIn(extra, p.subDistrict(), p.district(), p.state()));
        }
        String pref = norm(preferState);
        hits.sort(Comparator.comparing((Hit h) -> !h.exact)
                .thenComparing(h -> !h.place.name().equalsIgnoreCase(query)) // "Pothavaram" before "Potha Varam"
                .thenComparing(h -> !h.place.busesRun())
                .thenComparing(h -> !CITY.equals(h.place.kind()))
                .thenComparing(h -> pref.isEmpty() || !pref.equals(norm(h.place.state())))
                .thenComparing(h -> !TOWN.equals(h.place.kind()))
                .thenComparingInt(h -> h.key.length())
                .thenComparing(h -> h.place.name().toLowerCase(Locale.ROOT))
                .thenComparing(h -> Objects.toString(h.place.district(), "")));
        List<PlaceOption> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Hit h : hits) {
            PlaceOption p = h.place;
            String id = p.cityId() != null ? "c" + p.cityId()
                    : h.key + "|" + norm(p.subDistrict()) + "|" + norm(p.district()) + "|" + norm(p.state());
            if (seen.add(id)) out.add(p);
            if (out.size() == max) break;
        }
        return out;
    }

    private record Hit(PlaceOption place, String key, boolean exact) {}

    private void addIndexHits(List<Hit> hits, Set<String> cityKeys, String prefix, java.util.function.Predicate<PlaceOption> keep) {
        Shard s = shard(prefix);
        if (s == null) return;
        int i = s.firstAtOrAfter(prefix);
        for (; i < s.keys.length && s.keys[i].startsWith(prefix); i++) {
            String[] f = s.lines[i].split("\t", -1);
            String state = f[4], district = blankToNull(f[3]);
            // already a RideBooking city (same name in the same state and district): the city row is listed instead
            if (cityKeys.contains(s.keys[i] + "|" + norm(state) + "|" + norm(district))
                    || (district == null && cityKeys.contains(s.keys[i] + "|" + norm(state)))) continue;
            PlaceOption p = new PlaceOption(null, f[0], blankToNull(f[2]), district, state, "T".equals(f[1]) ? TOWN : VILLAGE, false);
            if (keep.test(p)) hits.add(new Hit(p, s.keys[i], s.keys[i].equals(prefix)));
        }
    }

    private static boolean allIn(List<String> words, String... fields) {
        String all = norm(String.join(" ", Arrays.stream(fields).filter(Objects::nonNull).toList()));
        return words.stream().allMatch(all::contains);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }

    /** Index file for the first two letters of the key, or null when no place name starts with them. */
    private Shard shard(String key) {
        String name = (key + "_").substring(0, 2);
        synchronized (cache) {
            Shard s = cache.get(name);
            if (s != null) return s;
        }
        Shard s = load(name);
        synchronized (cache) {
            cache.put(name, s);
        }
        return s.keys.length == 0 ? null : s;
    }

    private static Shard load(String name) {
        if (!name.matches("[\\p{Alnum}_]{2}")) return new Shard(new String[0], new String[0]);
        InputStream raw = BusPlaceSearch.class.getResourceAsStream("/geo/in/places/" + name + ".tsv.gz");
        if (raw == null) return new Shard(new String[0], new String[0]);
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(raw), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) if (!line.isEmpty()) lines.add(line);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String[] l = lines.toArray(String[]::new);
        String[] k = new String[l.length];
        for (int i = 0; i < l.length; i++) k[i] = norm(l[i].substring(0, l[i].indexOf('\t')));
        return new Shard(l, k);
    }

    /** Lines sorted by key (the build script sorts them). */
    private record Shard(String[] lines, String[] keys) {
        int firstAtOrAfter(String prefix) {
            int lo = 0, hi = keys.length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (keys[mid].compareTo(prefix) < 0) lo = mid + 1; else hi = mid;
            }
            return lo;
        }
    }
}
