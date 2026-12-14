package com.ridebokking.auth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EmailVerificationIT extends IntegrationTestBase {

    @Test
    void verifyEmailWithSingleUseLink() throws Exception {
        String user = login(TestAccounts.CUSTOMER_MALE);
        putJson("/api/me", user, Map.of("email", "verify.me@example.com")).andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));
        // No mail provider on the testing server: delivery is reported as TEST, never as sent.
        postJson("/api/me/email/verification", user, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery").value("TEST"));
        String token = read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/dev/email-token?email=verify.me@example.com").header("X-RB-Dev-Key", "testing-dev-key"))
                .andExpect(status().isOk()), "$.token");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/dev/email-token?email=verify.me@example.com")).andExpect(status().isNotFound());
        postJson("/api/auth/email/verify", null, Map.of("token", "wrong-token")).andExpect(status().isBadRequest());
        postJson("/api/auth/email/verify", null, Map.of("token", token)).andExpect(status().isOk());
        postJson("/api/auth/email/verify", null, Map.of("token", token)).andExpect(status().isBadRequest()); // single use
        get("/api/me", user).andExpect(jsonPath("$.emailVerified").value(true));
        postJson("/api/me/email/verification", user, null).andExpect(status().isConflict());
        // Changing the address needs a new verification.
        putJson("/api/me", user, Map.of("email", "new.address@example.com")).andExpect(jsonPath("$.emailVerified").value(false));
    }
}
