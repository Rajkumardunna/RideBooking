package com.ridebokking.payment;

import com.ridebokking.common.ApiException;
import com.ridebokking.payment.PaymentRepositories.PaymentWebhookEventRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Razorpay webhooks (payment.captured, order.paid, payment.failed, refund.processed, refund.failed).
 * The body is checked with HMAC-SHA256 and RB_RAZORPAY_WEBHOOK_SECRET before anything is read. Each event id is
 * stored, so a repeated delivery is acknowledged without doing the work twice. Unknown events are acknowledged
 * and ignored. Without a webhook secret the endpoint answers 404.
 */
@Service
public class RazorpayWebhookService {

    private static final Logger log = LoggerFactory.getLogger(RazorpayWebhookService.class);

    private final PaymentService payments;
    private final PaymentWebhookEventRepository events;
    private final String secret;
    private final JsonMapper json = JsonMapper.builder().build();

    public RazorpayWebhookService(PaymentService payments, PaymentWebhookEventRepository events,
                                  @Value("${rb.payment.razorpay.webhook-secret:}") String secret) {
        this.payments = payments;
        this.events = events;
        this.secret = secret == null ? "" : secret.trim();
    }

    public boolean enabled() { return !secret.isEmpty(); }

    @Transactional
    public Map<String, Object> handle(String body, String signature, String eventIdHeader) {
        if (!enabled()) throw ApiException.notFound("Endpoint");
        if (body == null || signature == null
                || !MessageDigest.isEqual(RazorpayPaymentGateway.hmacHex(secret, body).getBytes(StandardCharsets.UTF_8),
                                          signature.trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_SIGNATURE", "Signature check failed");
        }
        JsonNode root = json.readTree(body);
        String type = root.path("event").asString("");
        String eventId = eventIdHeader != null && !eventIdHeader.isBlank() ? eventIdHeader.trim()
                : root.path("id").asString(type + ":" + root.path("created_at").asString(""));
        if (events.existsByProviderAndEventId(RazorpayPaymentGateway.NAME, eventId)) {
            return Map.of("ok", true, "duplicate", true);
        }
        PaymentWebhookEvent e = new PaymentWebhookEvent();
        e.setProvider(RazorpayPaymentGateway.NAME);
        e.setEventId(cut(eventId, 100));
        e.setEventType(cut(type, 60));
        String status = "PROCESSED";
        String detail = null;
        JsonNode pay = root.path("payload").path("payment").path("entity");
        JsonNode refund = root.path("payload").path("refund").path("entity");
        switch (type) {
            case "payment.captured", "order.paid" -> {
                var p = payments.providerCaptured(pay.path("order_id").asString(), pay.path("id").asString(), pay.path("amount").asLong());
                if (p.isEmpty()) { status = "IGNORED"; detail = "Unknown order"; }
            }
            case "payment.failed" -> {
                var p = payments.providerFailed(pay.path("order_id").asString(), cut(pay.path("error_description").asString("Payment failed"), 200));
                if (p.isEmpty()) { status = "IGNORED"; detail = "Unknown order"; }
            }
            case "refund.processed", "refund.failed" -> {
                var r = payments.providerRefundResult(refund.path("id").asString(), "refund.processed".equals(type), type);
                if (r.isEmpty()) { status = "IGNORED"; detail = "Unknown refund"; }
            }
            default -> { status = "IGNORED"; detail = "Event not used"; }
        }
        e.setStatus(status);
        e.setDetail(detail);
        try {
            events.saveAndFlush(e);
        } catch (DataIntegrityViolationException dup) {
            // The same event arrived twice at the same moment: the other delivery is doing the work.
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_EVENT", "Already processing");
        }
        log.info("Razorpay webhook {} {} -> {}", type, eventId, status);
        return Map.of("ok", true, "status", status);
    }

    private static String cut(String s, int max) { return s == null ? null : s.length() > max ? s.substring(0, max) : s; }
}
