package com.ridebokking.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Push token lifecycle: one token per phone, removed with the login (logout = no more pushes to that phone). */
class PushTokenIT extends IntegrationTestBase {

    @Autowired UserSessionRepository sessions;
    @Autowired UserRepository users;

    @Test
    void sameTokenOnANewLoginReplacesTheOldOneAndLogoutStopsIt() throws Exception {
        Long id = users.findByPhone(TestAccounts.CUSTOMER_3).orElseThrow().getId();
        String token = "fcm-test-token-" + System.nanoTime();
        String first = login(TestAccounts.CUSTOMER_3);
        postJson("/api/me/push-token", first, Map.of("token", token)).andExpect(status().isOk());
        String second = login(TestAccounts.CUSTOMER_3);
        postJson("/api/me/push-token", second, Map.of("token", token)).andExpect(status().isOk());
        assertThat(sessions.activePushTokens(id).stream().filter(token::equals)).hasSize(1);

        postJson("/api/auth/logout", second, Map.of()).andExpect(status().isOk());
        assertThat(sessions.activePushTokens(id)).doesNotContain(token);
    }

    @Test
    void registrationNeedsSignInAndATokenValue() throws Exception {
        postJson("/api/me/push-token", null, Map.of("token", "x")).andExpect(status().isUnauthorized());
        postJson("/api/me/push-token", login(TestAccounts.CUSTOMER_3), Map.of("token", "")).andExpect(status().isBadRequest());
    }
}
