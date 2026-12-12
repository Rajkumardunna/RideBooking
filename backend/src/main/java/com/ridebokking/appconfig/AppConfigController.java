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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Everything the apps need at start-up, read live from Admin settings (no app rebuild needed).
 */
@RestController
public class AppConfigController {

    public static final List<String> APPROVED_ACCENTS = List.of("TEAL", "INDIGO", "CORAL", "AMBER", "EMERALD");
    public static final String DEVELOPER_CREDIT = "Developed by Rajkumardunna";

    private final SettingsService settings;
    private final I18nService i18n;
    private final PaymentService payments;
    private final AppProperties props;

    public AppConfigController(SettingsService settings, I18nService i18n, PaymentService payments, AppProperties props) {
        this.settings = settings;
        this.i18n = i18n;
        this.payments = payments;
        this.props = props;
    }

    @GetMapping("/api/public/app-config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("appName", "RideBokking");
        m.put("busBrand", "BookTheBus");
        m.put("developerCredit", DEVELOPER_CREDIT);
        m.put("environment", props.isTesting() ? "TESTING" : "PRODUCTION");
        m.put("minSupportedVersion", settings.getString("app.min_supported_version", "0.1.0"));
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
        return m;
    }
}
