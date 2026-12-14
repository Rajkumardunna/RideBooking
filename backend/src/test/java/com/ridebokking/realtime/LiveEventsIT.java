package com.ridebokking.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;

/** SOS events reach the staff topic and the user's own queue (gap C7), without personal data. */
class LiveEventsIT extends IntegrationTestBase {

    @Autowired @Qualifier("brokerChannel") AbstractSubscribableChannel broker;
    final List<Message<?>> seen = new CopyOnWriteArrayList<>();
    final ChannelInterceptor spy = new ChannelInterceptor() {
        @Override public Message<?> preSend(Message<?> m, MessageChannel c) { seen.add(m); return m; }
    };

    @BeforeEach void listen() { broker.addInterceptor(spy); }
    @AfterEach void stop() { broker.removeInterceptor(spy); }

    private List<String> destinations() {
        return seen.stream().map(m -> SimpMessageHeaderAccessor.getDestination(m.getHeaders())).toList();
    }

    @Test
    void sosIsPublishedLiveToStaffAndUser() throws Exception {
        String user = login(TestAccounts.CUSTOMER_3);
        long id = readLong(postJson("/api/sos", user, Map.of("latitude", 17.385, "longitude", 78.4867, "message", "help"))
                .andExpect(status().isOk()), "$.incident.id");
        assertThat(destinations()).contains("/topic/admin/sos");
        assertThat(destinations()).anyMatch(d -> d != null && d.startsWith("/user/") && d.endsWith("/queue/sos"));
        String payload = new String((byte[]) seen.stream()
                .filter(m -> "/topic/admin/sos".equals(SimpMessageHeaderAccessor.getDestination(m.getHeaders())))
                .findFirst().orElseThrow().getPayload());
        assertThat(payload).contains("SOS_RAISED").contains(String.valueOf(id)).doesNotContain("help").doesNotContain("78.48");
        postJson("/api/sos/" + id + "/safe", user, null).andExpect(status().isOk());
        assertThat(seen.stream().map(m -> new String((byte[]) m.getPayload()))).anyMatch(p -> p.contains("SOS_RESOLVED"));
    }
}
