package com.ridebokking.ads;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Home banner ads. Super Admin creates and schedules them; the customer app and website show the live ones.
 * A banner for one city is shown to people near that city (within {@link #NEAR_KM} km) or who picked it;
 * when the place of the person is unknown every live banner is shown (same rule as the service tiles).
 */
@Service
public class BannerService {

    public static final Set<String> SERVICES = Set.of("ALL", "BUS", "LOCAL_RIDE", "FRIENDLY_RIDE");
    static final double NEAR_KM = 50;
    /** Master switch: false = no banner ad is shown anywhere (banners keep their own Active setting). */
    public static final String ENABLED_KEY = "ads.banners_enabled";
    private static final Pattern WEB_URL = Pattern.compile("^https?://[^\\s]{3,490}$", Pattern.CASE_INSENSITIVE);
    /** In-app page (customer website path / app screen), for example /bus/search. */
    private static final Pattern APP_PATH = Pattern.compile("^/[A-Za-z0-9/_\\-?=&.%]{0,200}$");
    /** Phone call link, e.g. tel:+919876543210. */
    static final Pattern TEL = Pattern.compile("^tel:\\+?[0-9]{6,15}$");
    /** A photo uploaded through the RideBooking server (Upload photo button). */
    static final Pattern UPLOADED_IMAGE = Pattern.compile("^/api/public/ad-images/[a-f0-9]{32}\\.(jpg|png)$");

    private final HomeBannerRepository banners;
    private final CityRepository cities;
    private final AuditService audit;
    private final AdVideos videos;
    private final SettingsService settings;

    public BannerService(HomeBannerRepository banners, CityRepository cities, AuditService audit, AdVideos videos,
                         SettingsService settings) {
        this.banners = banners;
        this.cities = cities;
        this.audit = audit;
        this.videos = videos;
        this.settings = settings;
    }

    public record BannerRequest(String title, String subtitle, String buttonLabel, String imageUrl, String linkUrl, String advertiser, Long cityId, String service,
                                Integer sortOrder, Instant validFrom, Instant validTo, Boolean active, String reason, String videoUrl) {}

    public List<HomeBanner> all() { return banners.findAllByOrderBySortOrderAscIdDesc(); }

    @Transactional
    public HomeBanner save(Long id, BannerRequest r, Long actorId) {
        HomeBanner b = id == null ? new HomeBanner() : banners.findById(id).orElseThrow(() -> ApiException.notFound("Banner"));
        String before = id == null ? null : describe(b);
        if (r.title() != null) b.setTitle(r.title().strip());
        if (r.subtitle() != null) b.setSubtitle(r.subtitle().isBlank() ? null : r.subtitle().strip());
        if (r.buttonLabel() != null) b.setButtonLabel(r.buttonLabel().isBlank() ? null : r.buttonLabel().strip());
        if (r.imageUrl() != null) b.setImageUrl(r.imageUrl().strip());
        // Admin may add any valid video (the on/off switches only decide what the apps play)
        if (r.videoUrl() != null) b.setVideoUrl(videos.normalize(r.videoUrl(), false));
        if (r.linkUrl() != null) b.setLinkUrl(r.linkUrl().isBlank() ? null : r.linkUrl().strip());
        if (r.advertiser() != null) b.setAdvertiser(r.advertiser().isBlank() ? null : r.advertiser().strip());
        // The admin form sends cityId null for "All cities"
        b.setCityId(r.cityId());
        if (r.service() != null) b.setService(r.service().isBlank() ? "ALL" : r.service().strip().toUpperCase());
        if (r.sortOrder() != null) b.setSortOrder(r.sortOrder());
        if (r.validFrom() != null) b.setValidFrom(r.validFrom());
        if (r.validTo() != null) b.setValidTo(r.validTo());
        if (r.active() != null) b.setActive(r.active());

        if (b.getTitle() == null || b.getTitle().isEmpty() || b.getTitle().length() > 120) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Title is required (max 120 characters)");
        }
        validateCard(b.getSubtitle(), b.getButtonLabel());
        if (!validImage(b.getImageUrl())) {
            throw ApiException.badRequest("INVALID_IMAGE_URL", "Image address must start with https:// (or use Upload photo)");
        }
        if (!validLink(b.getLinkUrl())) {
            throw ApiException.badRequest("INVALID_LINK", "Link must be a web address (https://...), a phone call (tel:+91...) or a page like /bus/search");
        }
        if (b.getAdvertiser() != null && b.getAdvertiser().length() > 120) throw ApiException.badRequest("VALIDATION_FAILED", "Advertiser name is too long");
        if (!SERVICES.contains(b.getService())) throw ApiException.badRequest("INVALID_SERVICE", "Service must be ALL, BUS, LOCAL_RIDE or FRIENDLY_RIDE");
        if (b.getCityId() != null && !cities.existsById(b.getCityId())) throw ApiException.badRequest("INVALID_CITY", "Unknown city");
        if (b.getValidFrom() == null || b.getValidTo() == null) throw ApiException.badRequest("VALIDATION_FAILED", "Start and end dates are required");
        if (!b.getValidTo().isAfter(b.getValidFrom())) throw ApiException.badRequest("INVALID_DATES", "End must be after start");
        if (id == null) b.setCreatedBy(actorId);
        else b.setUpdatedAt(Instant.now());
        banners.save(b);
        audit.record(actorId, id == null ? "BANNER_CREATED" : "BANNER_UPDATED", "HOME_BANNER", b.getId(), before, describe(b), r.reason());
        return b;
    }

    static boolean validImage(String url) {
        return url != null && (WEB_URL.matcher(url).matches() || UPLOADED_IMAGE.matcher(url).matches());
    }

    static boolean validLink(String link) {
        return link == null || WEB_URL.matcher(link).matches() || APP_PATH.matcher(link).matches() || TEL.matcher(link).matches();
    }

    static void validateCard(String subtitle, String buttonLabel) {
        if (subtitle != null && subtitle.length() > 160) throw ApiException.badRequest("VALIDATION_FAILED", "One-line text is too long (max 160)");
        if (buttonLabel != null && buttonLabel.length() > 30) throw ApiException.badRequest("VALIDATION_FAILED", "Button word is too long (max 30)");
    }

    private static String describe(HomeBanner b) {
        return b.getTitle() + " city=" + b.getCityId() + " service=" + b.getService() + " " + b.getValidFrom() + ".." + b.getValidTo()
                + " active=" + b.isActive() + " image=" + b.getImageUrl() + " video=" + b.getVideoUrl() + " link=" + b.getLinkUrl();
    }

    /** Live banners for the home screen. lat/lng (phone position) or cityId (picked city) narrow city banners. Each one sent counts as a view.
     *  Empty (and no views counted) while the master switch is off. */
    @Transactional
    public List<Map<String, Object>> live(Double lat, Double lng, Long cityId, Instant now) {
        if (!settings.getBool(ENABLED_KEY, true)) return List.of();
        List<HomeBanner> list = banners.live(now);
        Map<Long, City> cityCache = new java.util.HashMap<>();
        List<HomeBanner> shown = list.stream().filter(b -> {
            if (b.getCityId() == null) return true;
            if (cityId != null) return b.getCityId().equals(cityId);
            if (lat == null || lng == null) return true;
            City c = cityCache.computeIfAbsent(b.getCityId(), k -> cities.findById(k).orElse(null));
            if (c == null || c.getLatitude() == null || c.getLongitude() == null) return true;
            return GeoUtils.distanceKm(lat, lng, c.getLatitude().doubleValue(), c.getLongitude().doubleValue()) <= NEAR_KM;
        }).toList();
        if (!shown.isEmpty()) banners.countViews(shown.stream().map(HomeBanner::getId).toList());
        return shown.stream().map(this::publicView).toList();
    }

    private Map<String, Object> publicView(HomeBanner b) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", b.getId());
        v.put("title", b.getTitle());
        v.put("subtitle", b.getSubtitle());
        v.put("buttonLabel", b.getButtonLabel());
        v.put("imageUrl", b.getImageUrl());
        videos.putPublic(v, b.getVideoUrl());
        v.put("linkUrl", b.getLinkUrl());
        v.put("service", b.getService());
        v.put("cityId", b.getCityId());
        return v;
    }

    /** Counts one tap on a banner (for advertiser reports). Unknown or inactive banners are ignored. */
    @Transactional
    public void click(Long id) { banners.countClick(id); }
}
