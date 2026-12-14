package com.ridebokking.payment;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.ridebokking.config.AppProperties;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Razorpay Standard Checkout (gap C3). Orders are created on the server; the app opens Razorpay's checkout with the
 * order id and the public key id; Razorpay returns payment id + signature, which is checked here with the key secret
 * (HMAC-SHA256 of "order_id|payment_id"). Webhooks are checked in RazorpayWebhookService.
 *
 * <p>Keys come only from environment variables (RB_RAZORPAY_KEY_ID / RB_RAZORPAY_KEY_SECRET). Outside production
 * only TEST keys (rzp_test_...) are accepted, so DEV can never take real money.
 */
@Component
@ConditionalOnProperty(name = "rb.payment.provider", havingValue = "RAZORPAY")
public class RazorpayPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentGateway.class);
    public static final String NAME = "RAZORPAY";

    private final String keyId;
    private final String keySecret;
    private final String baseUrl;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    public RazorpayPaymentGateway(AppProperties props,
                                  @Value("${rb.payment.razorpay.key-id:}") String keyId,
                                  @Value("${rb.payment.razorpay.key-secret:}") String keySecret,
                                  @Value("${rb.payment.razorpay.base-url:https://api.razorpay.com}") String baseUrl) {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new IllegalStateException("RB_PAYMENT_PROVIDER=RAZORPAY needs RB_RAZORPAY_KEY_ID and RB_RAZORPAY_KEY_SECRET");
        }
        if (props.isNonProduction() && !keyId.startsWith("rzp_test_")) {
            throw new IllegalStateException("Only Razorpay TEST keys (rzp_test_...) are allowed in the " + props.environmentLabel() + " environment");
        }
        this.keyId = keyId.trim();
        this.keySecret = keySecret.trim();
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        log.info("Razorpay gateway ready ({} mode)", this.keyId.startsWith("rzp_test_") ? "TEST" : "LIVE");
    }

    @Override public String name() { return NAME; }

    /** Public key id for the checkout screen (not a secret). */
    public String keyId() { return keyId; }

    public boolean testMode() { return keyId.startsWith("rzp_test_"); }

    @Override
    public String createOrder(Payment p) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", paise(p.getAmount()));
        body.put("currency", p.getCurrency());
        body.put("receipt", p.getPaymentRef());
        body.put("notes", Map.of("paymentRef", p.getPaymentRef(), "purpose", p.getPurpose()));
        JsonNode n = call("POST", "/v1/orders", body);
        return n.path("id").asString();
    }

    @Override
    public boolean verify(Payment p, String providerPaymentId, String signature) {
        if (p.getProviderOrderId() == null || providerPaymentId == null || signature == null) return false;
        String expected = hmacHex(keySecret, p.getProviderOrderId() + "|" + providerPaymentId);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.trim().getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        // The signature proves the payment belongs to this order; also make sure it was really captured.
        JsonNode pay = call("GET", "/v1/payments/" + urlPart(providerPaymentId), null);
        String status = pay.path("status").asString();
        if ("authorized".equals(status)) {
            pay = call("POST", "/v1/payments/" + urlPart(providerPaymentId) + "/capture",
                    Map.of("amount", paise(p.getAmount()), "currency", p.getCurrency()));
            status = pay.path("status").asString();
        }
        return "captured".equals(status) && pay.path("amount").asLong() == paise(p.getAmount())
                && p.getProviderOrderId().equals(pay.path("order_id").asString());
    }

    @Override
    public String refund(Payment p, BigDecimal amount) {
        JsonNode n = call("POST", "/v1/payments/" + urlPart(p.getProviderPaymentId()) + "/refund",
                Map.of("amount", paise(amount), "notes", Map.of("paymentRef", p.getPaymentRef())));
        return n.path("id").asString();
    }

    @Override public boolean refundsAreAsync() { return true; }

    /** Reconciliation: the captured payment of an order, if Razorpay has one (missed webhook / closed app). */
    @Override
    public Optional<String> capturedPaymentId(Payment p) {
        if (p.getProviderOrderId() == null) return Optional.empty();
        JsonNode list = call("GET", "/v1/orders/" + urlPart(p.getProviderOrderId()) + "/payments", null);
        for (JsonNode item : list.path("items")) {
            if ("captured".equals(item.path("status").asString()) && item.path("amount").asLong() == paise(p.getAmount())) {
                return Optional.of(item.path("id").asString());
            }
        }
        return Optional.empty();
    }

    static long paise(BigDecimal rupees) { return rupees.movePointRight(2).longValueExact(); }

    public static String hmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String urlPart(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_]{1,60}")) throw new IllegalArgumentException("Bad provider id");
        return id;
    }

    private JsonNode call(String method, String path, Object body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + Base64.getEncoder()
                            .encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8)))
                    .header("Accept", "application/json");
            if (body == null) {
                b.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                b.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            }
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) {
                // Razorpay's error description has no secrets; never log our request headers.
                String desc = json.readTree(r.body()).path("error").path("description").asString("HTTP " + r.statusCode());
                throw new IllegalStateException("Razorpay: " + desc);
            }
            return json.readTree(r.body());
        } catch (IOException e) {
            throw new IllegalStateException("Razorpay is not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }
}
