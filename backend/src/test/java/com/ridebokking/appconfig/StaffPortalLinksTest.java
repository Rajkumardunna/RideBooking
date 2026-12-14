package com.ridebokking.appconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The mobile app shows staff (admins, operators) a link to their web portal. The addresses come from
 * RB_PUBLIC_ADMIN_WEB_URL / RB_PUBLIC_OPERATOR_WEB_URL; trailing slashes are removed and only safe links are sent.
 */
class StaffPortalLinksTest {

    @Test
    void httpsLinksAreCleanedAndUnsafeOnesDropped() {
        assertEquals(Map.of("admin", "https://admin.example.com"),
                AppConfigController.portalLinks(" https://admin.example.com/ ", "javascript:alert(1)", false));
        assertEquals(Map.of("operator", "https://op.example.com"),
                AppConfigController.portalLinks("", "https://op.example.com//", false));
    }

    @Test
    void plainHttpOnlyInTheLocalTestingEnvironment() {
        assertEquals(Map.of(), AppConfigController.portalLinks("http://192.168.1.5:5173", null, false));
        assertEquals(Map.of("admin", "http://192.168.1.5:5173"),
                AppConfigController.portalLinks("http://192.168.1.5:5173", null, true));
    }
}
