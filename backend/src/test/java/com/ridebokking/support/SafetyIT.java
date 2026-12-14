package com.ridebokking.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SafetyIT extends IntegrationTestBase {

    @Test
    void trustedContactsAreLimitedToFive() throws Exception {
        String user = login(TestAccounts.CUSTOMER_3);
        for (int i = 1; i <= 5; i++) {
            postJson("/api/safety/trusted-contacts", user, Map.of("name", "Contact " + i, "phone", "988000000" + i, "relation", "Friend"))
                    .andExpect(status().isOk());
        }
        postJson("/api/safety/trusted-contacts", user, Map.of("name", "Contact 6", "phone", "9880000006"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TRUSTED_CONTACT_LIMIT"));
        get("/api/safety/trusted-contacts", user).andExpect(jsonPath("$.length()").value(5));
        long first = readLong(get("/api/safety/trusted-contacts", user), "$[0].id");
        // another user cannot delete it
        deleteJson("/api/safety/trusted-contacts/" + first, login(TestAccounts.CUSTOMER_MALE), null).andExpect(status().isNotFound());
        deleteJson("/api/safety/trusted-contacts/" + first, user, null).andExpect(status().isOk());
        postJson("/api/safety/trusted-contacts", user, Map.of("name", "Bad", "phone", "12345")).andExpect(status().isBadRequest());
    }

    @Test
    void sosRaiseAcknowledgeResolveWithAudit() throws Exception {
        String user = login(TestAccounts.CUSTOMER_FEMALE);
        postJson("/api/safety/trusted-contacts", user, Map.of("name", "Sister", "phone", "9870000001", "relation", "Sister"))
                .andExpect(status().isOk());

        var sos = postJson("/api/sos", user, Map.of("rideType", "LOCAL_RIDE", "rideId", 55, "latitude", 17.385, "longitude", 78.4867,
                "message", "Driver going wrong way"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.status").value("OPEN"))
                .andExpect(jsonPath("$.emergencyNumber").value("112"))
                .andExpect(jsonPath("$.noticeKey").value("sos.notice"))
                .andExpect(jsonPath("$.contactAlerts.length()").value(1))
                .andExpect(jsonPath("$.contactAlerts[0].status").value("TEST_ONLY"))
                .andExpect(jsonPath("$.contactAlerts[0].provider").value("LOG_TEST"));
        long id = readLong(sos, "$.incident.id");

        postJson("/api/sos/" + id + "/location", user, Map.of("latitude", 17.39, "longitude", 78.49)).andExpect(status().isOk());

        get("/api/admin/sos", user).andExpect(status().isForbidden());
        get("/api/admin/sos", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());

        String support = login(TestAccounts.SUPPORT_ADMIN);
        get("/api/admin/sos?status=OPEN", support).andExpect(jsonPath("$.content[?(@.id == " + id + ")]").exists());
        get("/api/admin/sos/" + id, support).andExpect(jsonPath("$.contactAlerts[0].contactName").value("Sister"));
        postJson("/api/admin/sos/" + id + "/acknowledge", support, Map.of("note", "Calling the customer"))
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        postJson("/api/admin/sos/" + id + "/acknowledge", support, Map.of("note", "again")).andExpect(status().isConflict());
        postJson("/api/admin/sos/" + id + "/resolve", support, Map.of()).andExpect(status().isBadRequest());
        postJson("/api/admin/sos/" + id + "/resolve", support, Map.of("note", "Customer safe, driver suspended for review"))
                .andExpect(jsonPath("$.status").value("RESOLVED"));
        get("/api/admin/audit-logs?entityType=SOS&entityId=" + id, support)
                .andExpect(jsonPath("$.content[?(@.action == 'SOS_RAISED')]").exists())
                .andExpect(jsonPath("$.content[?(@.action == 'SOS_ACKNOWLEDGED')]").exists())
                .andExpect(jsonPath("$.content[?(@.action == 'SOS_RESOLVED')]").exists());
        get("/api/sos", user).andExpect(jsonPath("$[0].status").value("RESOLVED"));
    }

    @Test
    void userMarksSelfSafe() throws Exception {
        String user = login(TestAccounts.CUSTOMER_MALE);
        long id = readLong(postJson("/api/sos", user, Map.of("latitude", 16.5, "longitude", 80.6)), "$.incident.id");
        postJson("/api/sos/" + id + "/safe", user, null).andExpect(jsonPath("$.status").value("RESOLVED"));
        postJson("/api/sos/" + id + "/location", user, Map.of("latitude", 16.5, "longitude", 80.6)).andExpect(status().isConflict());
    }

    @Test
    void blockAndReportWithAdminReview() throws Exception {
        String a = login(TestAccounts.CUSTOMER_MALE);
        String b = login(TestAccounts.CUSTOMER_FEMALE);
        long aId = readLong(get("/api/me", a), "$.id");
        long bId = readLong(get("/api/me", b), "$.id");

        postJson("/api/safety/blocks", a, Map.of("userId", aId)).andExpect(status().isBadRequest());
        postJson("/api/safety/blocks", a, Map.of("userId", bId, "reason", "Rude")).andExpect(status().isOk());
        postJson("/api/safety/blocks", a, Map.of("userId", bId, "reason", "Rude")).andExpect(status().isOk()); // idempotent
        get("/api/safety/blocks", a).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].blockedId").value(bId));
        deleteJson("/api/safety/blocks/" + bId, a, null).andExpect(status().isOk());
        get("/api/safety/blocks", a).andExpect(jsonPath("$.length()").value(0));

        var rep = postJson("/api/safety/reports", b, Map.of("reportedUserId", aId, "rideType", "FRIENDLY_RIDE", "rideId", 9,
                "reason", "HARASSMENT", "details", "Repeated calls"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        long repId = readLong(rep, "$.id");
        postJson("/api/safety/reports", b, Map.of("reportedUserId", aId, "reason", "SOMETHING")).andExpect(status().isBadRequest());

        String support = login(TestAccounts.SUPPORT_ADMIN);
        postJson("/api/admin/safety/reports/" + repId + "/review", support, Map.of("status", "CLOSED", "note", "x"))
                .andExpect(status().isBadRequest());
        postJson("/api/admin/safety/reports/" + repId + "/review", support, Map.of("status", "ACTION_TAKEN", "note", "Warned the user"))
                .andExpect(jsonPath("$.status").value("ACTION_TAKEN"));
        get("/api/safety/reports", b).andExpect(jsonPath("$[0].status").value("ACTION_TAKEN"));
        postJson("/api/admin/safety/reports/" + repId + "/review", b, Map.of("status", "DISMISSED", "note", "x"))
                .andExpect(status().isForbidden());
    }
}
