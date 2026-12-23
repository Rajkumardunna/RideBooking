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

    /** Android notification channel of the app for ride requests (rings with the alarm-style sound, see push.dart). */
    public static final String RIDE_OFFER_CHANNEL = "ride_offers";
    public static final String GENERAL_CHANNEL = "general";

    @Override
    public void send(User user, String title, String body) {
        send(user, title, body, Map.of());
    }

    @Override
    public void send(User user, String title, String body, Map<String, String> data) {
        List<String> tokens = user.getId() == null ? List.of() : sessions.activePushTokens(user.getId());
        if (tokens.isEmpty()) throw new IllegalStateException("No device registered for push");
        int ok = 0;
        String last = null;
        for (String t : tokens) {
            Map<String, Object> msg = Map.of("message", message(t, title, body, data));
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

    /**
     * FCM v1 message. A ride offer is sent with high priority on the app's ringing channel, a short time-to-live (an
     * old request is useless) and the data the app needs to open it; other pushes use the general channel.
     */
    static Map<String, Object> message(String token, String title, String body, Map<String, String> data) {
        Map<String, String> d = data == null ? Map.of() : data;
        boolean offer = "RIDE_OFFER".equals(d.get("type"));
        Map<String, Object> androidNotification = new java.util.LinkedHashMap<>();
        androidNotification.put("channel_id", offer ? offerChannel(d.get("channel")) : GENERAL_CHANNEL);
        androidNotification.put("sound", "default");
        if (offer) {
            androidNotification.put("notification_priority", "PRIORITY_MAX");
            androidNotification.put("visibility", "PUBLIC");
            androidNotification.put("default_vibrate_timings", true);
        }
        Map<String, Object> android = new java.util.LinkedHashMap<>();
        android.put("priority", "high");
        if (offer) android.put("ttl", "40s");
        android.put("notification", androidNotification);
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("token", token);
        m.put("notification", Map.of("title", title == null ? "" : title, "body", body == null ? "" : body));
        if (!d.isEmpty()) m.put("data", d);
        m.put("android", android);
        return m;
    }

    /** The ringing channel for the ringtone chosen in Admin (see RideRingtones.channel), or the first app version's channel. */
    private static String offerChannel(String c) {
        return c != null && c.matches(RIDE_OFFER_CHANNEL + "[a-z_]{0,60}") ? c : RIDE_OFFER_CHANNEL;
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
