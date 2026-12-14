package com.ridebokking.notification;

import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.user.User;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Firebase Cloud Messaging (HTTP v1) push sender, RB_PUSH_PROVIDER=FCM. The service-account JSON comes from
 * RB_FCM_SERVICE_ACCOUNT_JSON_BASE64 (base64 of the whole file; environment only). Sends to every active device
 * token of the user (tokens are registered by the apps via POST /api/me/push-token). Throws when no device got
 * it, so the notification is recorded as FAILED with the reason.
 */
@Component
@ConditionalOnProperty(name = "rb.notify.push", havingValue = "FCM")
public class FcmPushSender implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);

    private final UserSessionRepository sessions;
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String projectId;
    private final String clientEmail;
    private final PrivateKey key;
    private final String tokenUri;
    private final String fcmBase;
    private String accessToken;
    private Instant accessTokenExpires = Instant.EPOCH;

    public FcmPushSender(UserSessionRepository sessions,
                         @Value("${rb.notify.fcm.service-account-json-base64:}") String saBase64,
                         @Value("${rb.notify.fcm.base-url:https://fcm.googleapis.com}") String fcmBase) {
        this.sessions = sessions;
        if (saBase64 == null || saBase64.isBlank()) {
            throw new IllegalStateException("RB_PUSH_PROVIDER=FCM needs RB_FCM_SERVICE_ACCOUNT_JSON_BASE64");
        }
        JsonNode sa = json.readTree(new String(Base64.getDecoder().decode(saBase64.trim()), StandardCharsets.UTF_8));
        this.projectId = sa.path("project_id").asString();
        this.clientEmail = sa.path("client_email").asString();
        this.tokenUri = sa.path("token_uri").asString("https://oauth2.googleapis.com/token");
        this.fcmBase = fcmBase.replaceAll("/+$", "");
        this.key = privateKey(sa.path("private_key").asString());
        log.info("Push: Firebase Cloud Messaging for project {}", projectId);
    }

    @Override public String channel() { return "PUSH"; }

    @Override public String providerName() { return "FCM"; }

    @Override
    public void send(User user, String title, String body) {
        List<String> tokens = user.getId() == null ? List.of() : sessions.activePushTokens(user.getId());
        if (tokens.isEmpty()) throw new IllegalStateException("No device registered for push");
        int ok = 0;
        String last = null;
        for (String t : tokens) {
            Map<String, Object> msg = Map.of("message", Map.of("token", t,
                    "notification", Map.of("title", title == null ? "" : title, "body", body == null ? "" : body),
                    "android", Map.of("priority", "high")));
            HttpResponse<String> r = post(fcmBase + "/v1/projects/" + projectId + "/messages:send", "application/json",
                    json.writeValueAsString(msg), true);
            if (r.statusCode() / 100 == 2) ok++;
            else {
                last = "HTTP " + r.statusCode();
                // App uninstalled or token replaced: Firebase answers 404 UNREGISTERED. Stop using that token.
                if (r.statusCode() == 404 || (r.statusCode() == 400 && r.body() != null && r.body().contains("UNREGISTERED"))) {
                    sessions.clearPushToken(t);
                }
            }
        }
        if (ok == 0) throw new IllegalStateException("Push not delivered (" + last + ")");
    }

    private synchronized String accessToken() {
        if (accessToken != null && Instant.now().isBefore(accessTokenExpires.minusSeconds(60))) return accessToken;
        long now = Instant.now().getEpochSecond();
        String header = b64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
        String claims = b64(json.writeValueAsString(Map.of("iss", clientEmail,
                "scope", "https://www.googleapis.com/auth/firebase.messaging", "aud", tokenUri, "iat", now, "exp", now + 3600)));
        String unsigned = header + "." + claims;
        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(key);
            sig.update(unsigned.getBytes(StandardCharsets.UTF_8));
            String assertion = unsigned + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign());
            HttpResponse<String> r = post(tokenUri, "application/x-www-form-urlencoded",
                    "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8)
                            + "&assertion=" + assertion, false);
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("Firebase sign-in failed (HTTP " + r.statusCode() + ")");
            JsonNode n = json.readTree(r.body());
            accessToken = n.path("access_token").asString();
            accessTokenExpires = Instant.now().plusSeconds(n.path("expires_in").asLong(3600));
            return accessToken;
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Firebase key problem", e);
        }
    }

    private HttpResponse<String> post(String url, String type, String body, boolean auth) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofString(body));
            if (auth) b.header("Authorization", "Bearer " + accessToken());
            return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("Firebase not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    private static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    static PrivateKey privateKey(String pem) {
        try {
            String clean = pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "")
                    .replace("\\n", "").replaceAll("\\s", "");
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(clean)));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid Firebase private key", e);
        }
    }
}
