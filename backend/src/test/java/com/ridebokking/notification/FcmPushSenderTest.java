package com.ridebokking.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.user.User;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** FCM HTTP v1 sender against a local stand-in for Google's token and FCM endpoints. */
class FcmPushSenderTest {

    static final List<String> cleared = new CopyOnWriteArrayList<>();

    static UserSessionRepository tokens(List<String> t) {
        return (UserSessionRepository) Proxy.newProxyInstance(UserSessionRepository.class.getClassLoader(),
                new Class<?>[]{UserSessionRepository.class}, (p, m, a) -> {
                    if ("activePushTokens".equals(m.getName())) return t;
                    if ("clearPushToken".equals(m.getName())) cleared.add((String) a[0]);
                    return null;
                });
    }

    @Test
    void signsInAndSendsToEveryDevice() throws Exception {
        List<String> calls = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(ex.getRequestURI().getPath() + " " + ex.getRequestHeaders().getFirst("Authorization") + " " + body);
            boolean dead = body.contains("tokDead");
            byte[] out = ex.getRequestURI().getPath().equals("/token")
                    ? "{\"access_token\":\"ya29.test\",\"expires_in\":3600}".getBytes()
                    : dead ? "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}".getBytes() : "{\"name\":\"x\"}".getBytes();
            ex.sendResponseHeaders(dead ? 404 : 200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            String pem = "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder().encodeToString(gen.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            String sa = "{\"project_id\":\"rb-dev\",\"client_email\":\"push@rb-dev.iam.gserviceaccount.com\",\"token_uri\":\""
                    + base + "/token\",\"private_key\":\"" + pem.replace("\r", "").replace("\n", "\\n") + "\"}";
            String saB64 = Base64.getEncoder().encodeToString(sa.getBytes(StandardCharsets.UTF_8));
            FcmPushSender s = new FcmPushSender(tokens(List.of("tokA", "tokB")), saB64, base);
            User u = new User();
            u.setId(5L);
            s.send(u, "Ride update", "Driver arriving");
            assertThat(calls.get(0)).startsWith("/token").contains("assertion=");
            assertThat(calls.stream().filter(c -> c.startsWith("/v1/projects/rb-dev/messages:send Bearer ya29.test"))).hasSize(2);
            assertThat(calls.get(1)).contains("tokA").contains("Driver arriving");

            // A token Firebase no longer knows is removed; delivery to the live phone still counts.
            new FcmPushSender(tokens(List.of("tokDead", "tokC")), saB64, base).send(u, "t", "b");
            assertThat(cleared).containsExactly("tokDead");

            FcmPushSender none = new FcmPushSender(tokens(List.of()), saB64, base);
            assertThatThrownBy(() -> none.send(u, "t", "b")).hasMessageContaining("No device");
            assertThatThrownBy(() -> new FcmPushSender(tokens(List.of()), "", base)).hasMessageContaining("RB_FCM_SERVICE_ACCOUNT_JSON_BASE64");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void rideOfferIsSentOnTheRingingChannelWithData() {
        var m = FcmPushSender.message("tok", "New ride request", "BIKE 1.2 km", java.util.Map.of("type", "RIDE_OFFER", "rideId", "7"));
        assertThat(m.get("data")).isEqualTo(java.util.Map.of("type", "RIDE_OFFER", "rideId", "7"));
        var android = (java.util.Map<String, Object>) m.get("android");
        assertThat(android.get("priority")).isEqualTo("high");
        assertThat(android.get("ttl")).isEqualTo("40s");
        assertThat(((java.util.Map<String, Object>) android.get("notification")).get("channel_id")).isEqualTo("ride_offers");

        var ringing = FcmPushSender.message("tok", "t", "b", java.util.Map.of("type", "RIDE_OFFER", "channel", "ride_offers_digital_ring_alarm"));
        assertThat(((java.util.Map<String, Object>) ((java.util.Map<String, Object>) ringing.get("android")).get("notification")).get("channel_id"))
                .isEqualTo("ride_offers_digital_ring_alarm");

        var plain = FcmPushSender.message("tok", "Ride update", "x", java.util.Map.of());
        assertThat(plain).doesNotContainKey("data");
        var a2 = (java.util.Map<String, Object>) plain.get("android");
        assertThat(a2).doesNotContainKey("ttl");
        assertThat(((java.util.Map<String, Object>) a2.get("notification")).get("channel_id")).isEqualTo("general");
    }
}
