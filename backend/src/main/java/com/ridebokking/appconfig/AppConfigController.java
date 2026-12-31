package com.ridebokking.appconfig;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.config.AppProperties;
import com.ridebokking.i18n.I18nService;
import com.ridebokking.i18n.Language;
import com.ridebokking.payment.PaymentService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Everything the apps need at start-up, read live from Admin settings (no app rebuild needed).
 */
@RestController
public class AppConfigController {

    public static final List<String> APPROVED_ACCENTS = List.of("TEAL", "INDIGO", "CORAL", "AMBER", "EMERALD");

    private final SettingsService settings;
    private final I18nService i18n;
    private final PaymentService payments;
    private final AppProperties props;
    private final BrandingConfig branding;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.bus.service.BirthdayOffer birthday;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers launchOffers;
    @org.springframework.beans.factory.annotation.Autowired
    private ReleaseFeed releaseFeed;
    private final String adminWebUrl;
    private final String operatorWebUrl;
    private final String customerWebUrl;

    public AppConfigController(SettingsService settings, I18nService i18n, PaymentService payments, AppProperties props, BrandingConfig branding,
                               @Value("${rb.public.admin-web-url:}") String adminWebUrl,
                               @Value("${rb.public.operator-web-url:}") String operatorWebUrl,
                               @Value("${rb.public.customer-web-url:}") String customerWebUrl) {
        this.adminWebUrl = adminWebUrl;
        this.customerWebUrl = customerWebUrl;
        this.operatorWebUrl = operatorWebUrl;
        this.settings = settings;
        this.branding = branding;
        this.i18n = i18n;
        this.payments = payments;
        this.props = props;
    }

    @GetMapping("/api/public/app-config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> brand = branding.branding();
        m.put("appName", brand.get("appName"));
        m.put("busBrand", BrandingConfig.SERVICES.get("BUS"));
        m.put("branding", brand);
        m.put("splash", branding.splash());
        m.put("developerCredit", branding.developerCredit());
        m.put("environment", props.environmentLabel());
        m.put("minSupportedVersion", settings.getString("app.min_supported_version", "0.1.0"));
        m.put("latestRelease", latestRelease());
        m.put("defaultLanguage", i18n.defaultLanguage());
        m.put("languages", i18n.enabledLanguages().stream()
                .map((Language l) -> Map.of("code", l.getCode(), "name", l.getName(), "nativeName", l.getNativeName())).toList());
        Map<String, Object> theme = new LinkedHashMap<>();
        theme.put("defaultMode", settings.getString("app.default_theme", "SYSTEM"));
        String accent = settings.getString("app.default_accent", "TEAL");
        theme.put("defaultAccent", APPROVED_ACCENTS.contains(accent) ? accent : "TEAL");
        theme.put("approvedAccents", APPROVED_ACCENTS);
        m.put("theme", theme);
        // EverlastingLove: a short scrolling intro, shown at most once per day by the app. Never the app name.
        m.put("everlastingLoveIntro", Map.of("enabled", settings.getBool("app.intro.everlasting_love.enabled", true), "frequency", "ONCE_PER_DAY"));
        m.put("paymentMethods", new TreeSet<>(payments.enabledMethods()));
        m.put("paymentProvider", payments.providerName());
        m.put("paymentSandbox", "SANDBOX_SIMULATOR".equals(payments.providerName()));
        m.put("walletEnabled", payments.enabledMethods().contains("WALLET"));
        m.put("emergencyNumber", settings.getString("support.emergency_number", "112"));
        String phone = settings.getString("support.phone", "");
        if (!phone.isBlank()) m.put("supportPhone", phone);
        // Business details for the website's About, Contact and policy pages (Admin > Settings, category COMPANY).
        Map<String, String> company = new LinkedHashMap<>();
        putIfSet(company, "legalName", settings.getString("company.legal_name", ""));
        putIfSet(company, "address", settings.getString("company.address", ""));
        putIfSet(company, "email", settings.getString("support.email", ""));
        putIfSet(company, "phone", phone);
        putIfSet(company, "hours", settings.getString("support.hours", ""));
        putIfSet(company, "refundDays", settings.getString("company.refund_days", ""));
        putIfSet(company, "grievanceOfficer", settings.getString("company.grievance_officer", ""));
        m.put("company", company);
        // Date of birth at sign-up and in the profile, with the birthday offer text (Admin > Settings, category BIRTHDAY).
        m.put("dateOfBirth", birthday.publicConfig());
        // false = the app and website show only Driver sign-up and Bus operator sign-up (Admin > Launch offer).
        m.put("customerBooking", launchOffers.customerBooking());
        m.put("launch", launchOffers.publicConfig());
        // Names of bus facilities (Admin > Settings, bus.amenity.labels).
        m.put("amenityLabels", com.ridebokking.bus.service.AmenityLabels.of(settings.getString(com.ridebokking.bus.service.AmenityLabels.SETTING, null)));
        // Staff web portals, so the app can show admins and operators the right address. Only safe links are given.
        Map<String, String> portals = portalLinks(adminWebUrl, operatorWebUrl, props.isTesting());
        if (!portals.isEmpty()) m.put("portals", portals);
        // Customer website (RB_PUBLIC_CUSTOMER_WEB_URL): the operator portal links new bus operators there to create an account.
        String customerSite = customerWebsite(customerWebUrl, props.isTesting());
        if (customerSite != null) m.put("customerWebsite", customerSite);
        return m;
    }

    private static void putIfSet(Map<String, String> m, String key, String value) {
        if (value != null && !value.isBlank()) m.put(key, value.trim());
    }

    private static String cleanUrl(String url) {
        return url == null ? "" : url.trim().replaceAll("/+$", "");
    }

    /** Portal links for the app: https always; plain http only in the local testing environment; anything else dropped. */
    static Map<String, String> portalLinks(String adminWebUrl, String operatorWebUrl, boolean testing) {
        Map<String, String> portals = new LinkedHashMap<>();
        String admin = cleanUrl(adminWebUrl), operator = cleanUrl(operatorWebUrl);
        if (safeLink(admin, testing)) portals.put("admin", admin);
        if (safeLink(operator, testing)) portals.put("operator", operator);
        return portals;
    }

    static String customerWebsite(String customerWebUrl, boolean testing) {
        String url = cleanUrl(customerWebUrl);
        return safeLink(url, testing) ? url : null;
    }

    private static boolean safeLink(String url, boolean testing) {
        return url.startsWith("https://") || (testing && url.startsWith("http://"));
    }

    /**
     * The newest app release for the in-app update notice. The download link is given only when it is safe:
     * https always, plain http only in the testing environment (local network). The app never installs by itself:
     * it opens the link, and Android asks the user to confirm the install and checks the signing key.
     * With app.release_feed.enabled the newest published build is used by itself; the typed values are used when they
     * have a higher build number or when the feed has no answer.
     */
    Map<String, Object> latestRelease() {
        Map<String, Object> r = new LinkedHashMap<>();
        int typedBuild = settings.getInt("app.latest_build", 1);
        ReleaseFeed.Release fed = releaseFeed.current().filter(f -> f.build() >= typedBuild).orElse(null);
        r.put("version", fed != null ? fed.version() : settings.getString("app.latest_version", "0.1.0"));
        r.put("build", fed != null ? fed.build() : typedBuild);
        // Apps below this build number must update (force update); 0 = none.
        r.put("minBuild", Math.max(0, settings.getInt("app.min_build", 0)));
        r.put("channel", props.environmentLabel());
        String notes = fed != null && fed.notes() != null ? fed.notes() : settings.getString("app.release_notes", "-");
        if (!"-".equals(notes)) r.put("releaseNotes", notes);
        if (fed != null) {
            r.put("apkUrl", fed.apkUrl());
            r.put("sha256", fed.sha256());
            return r;
        }
        String url = settings.getString("app.apk_url", "-");
        if (url.startsWith("https://") || (props.isTesting() && url.startsWith("http://"))) r.put("apkUrl", url);
        String sha = settings.getString("app.apk_sha256", "-");
        if (sha.matches("[0-9a-fA-F]{64}")) r.put("sha256", sha.toLowerCase());
        return r;
    }
}
