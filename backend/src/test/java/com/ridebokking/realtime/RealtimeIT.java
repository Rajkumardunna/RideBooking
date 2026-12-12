package com.ridebokking.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RealtimeIT extends IntegrationTestBase {

    @Autowired RealtimePublisher publisher;

    @Test
    void websocketHandshakeNeedsLogin() throws Exception {
        get("/ws", null).andExpect(status().isUnauthorized());
        get("/ws?access_token=not-a-real-token", null).andExpect(status().isUnauthorized());
        String token = login(TestAccounts.CUSTOMER_MALE);
        // A plain HTTP GET with a valid token passes security; the WebSocket handler then asks for an Upgrade.
        int code = get("/ws?access_token=" + token, null).andReturn().getResponse().getStatus();
        assertThat(code).isNotIn(401, 403);
    }

    @Test
    void publisherNeverThrows() {
        publisher.publishToUser(1L, "ride", Map.of("status", "ARRIVING"));
        publisher.publishToTopic("bus-trip/1/location", Map.of("lat", 17.4, "lng", 78.5));
        publisher.publishToTopic("../bad topic!", Map.of()); // rejected inside, logged, no exception
    }
}
