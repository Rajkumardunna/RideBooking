package com.ridebokking.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.payment.PaymentRepositories.RefundRepository;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Signed, idempotent Razorpay webhooks (the gateway itself is not needed to receive them). */
class RazorpayWebhookIT extends IntegrationTestBase {

    static final String SECRET = "test-only-webhook-secret";
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;
    @Autowired UserRepository users;

    ResultActions hook(String eventId, String body, String signature) throws Exception {
        return mvc.perform(post("/api/public/payments/razorpay/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Event-Id", eventId).header("X-Razorpay-Signature", signature).content(body));
    }

    ResultActions signed(String eventId, String body) throws Exception {
        return hook(eventId, body, RazorpayPaymentGateway.hmacHex(SECRET, body));
    }

    Payment pending(String orderId) {
        Payment p = new Payment();
        p.setPaymentRef("PAYW" + UUID.randomUUID().toString().substring(0, 8));
        p.setUserId(users.findByPhone(TestAccounts.CUSTOMER_MALE).orElseThrow().getId());
        p.setPurpose("WEBHOOK_TEST");
        p.setReferenceId(System.nanoTime());
        p.setAmount(new BigDecimal("250.00"));
        p.setMethod("UPI");
        p.setProvider("RAZORPAY");
        p.setProviderOrderId(orderId);
        p.setStatus(Payment.CREATED);
        p.setIdempotencyKey("wh-" + UUID.randomUUID());
        return payments.save(p);
    }

    static String captured(String orderId, String payId, long paise) {
        return "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"" + payId
                + "\",\"order_id\":\"" + orderId + "\",\"amount\":" + paise + ",\"status\":\"captured\"}}}}";
    }

    @Test
    void capturedEventCompletesThePaymentOnce() throws Exception {
        Payment p = pending("order_W1");
        String body = captured("order_W1", "pay_W1", 25000);
        hook("evt_bad", body, "0000").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_SIGNATURE"));
        assertThat(payments.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(Payment.CREATED);
        signed("evt_W1", body).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROCESSED"));
        Payment after = payments.findById(p.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(Payment.SUCCESS);
        assertThat(after.getProviderPaymentId()).isEqualTo("pay_W1");
        signed("evt_W1", body).andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));
    }

    @Test
    void wrongAmountIsNotAccepted() throws Exception {
        Payment p = pending("order_W2");
        signed("evt_W2", captured("order_W2", "pay_W2", 100)).andExpect(status().isOk());
        assertThat(payments.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(Payment.CREATED);
    }

    @Test
    void failedEventFailsTheAttempt() throws Exception {
        Payment p = pending("order_W3");
        signed("evt_W3", "{\"event\":\"payment.failed\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_W3\",\"order_id\":\"order_W3\","
                + "\"amount\":25000,\"error_description\":\"Card declined\"}}}}").andExpect(status().isOk());
        Payment after = payments.findById(p.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(Payment.FAILED);
        assertThat(after.getFailureReason()).isEqualTo("Card declined");
    }

    @Test
    void refundEventsSettleTheRefundAndTheAccounting() throws Exception {
        Payment p = pending("order_W4");
        p.setStatus(Payment.PARTIALLY_REFUNDED);
        p.setRefundedAmount(new BigDecimal("100.00"));
        payments.save(p);
        Refund r = new Refund();
        r.setRefundRef("RFDW" + UUID.randomUUID().toString().substring(0, 8));
        r.setPaymentId(p.getId());
        r.setAmount(new BigDecimal("100.00"));
        r.setReason("test");
        r.setStatus("PROCESSING");
        r.setProviderRefundId("rfnd_W4");
        refunds.save(r);
        signed("evt_W4", "{\"event\":\"refund.failed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\"rfnd_W4\",\"payment_id\":\"pay_x\"}}}}")
                .andExpect(status().isOk());
        assertThat(refunds.findById(r.getId()).orElseThrow().getStatus()).isEqualTo("FAILED");
        Payment after = payments.findById(p.getId()).orElseThrow();
        assertThat(after.getRefundedAmount()).isEqualByComparingTo("0");
        assertThat(after.getStatus()).isEqualTo(Payment.SUCCESS);

        Refund r2 = new Refund();
        r2.setRefundRef("RFDW" + UUID.randomUUID().toString().substring(0, 8));
        r2.setPaymentId(p.getId());
        r2.setAmount(new BigDecimal("50.00"));
        r2.setReason("test");
        r2.setStatus("PROCESSING");
        r2.setProviderRefundId("rfnd_W5");
        refunds.save(r2);
        signed("evt_W5", "{\"event\":\"refund.processed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\"rfnd_W5\"}}}}").andExpect(status().isOk());
        assertThat(refunds.findById(r2.getId()).orElseThrow().getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void unknownEventsAreAcknowledged() throws Exception {
        signed("evt_W6", "{\"event\":\"subscription.charged\",\"payload\":{}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IGNORED"));
    }
}
