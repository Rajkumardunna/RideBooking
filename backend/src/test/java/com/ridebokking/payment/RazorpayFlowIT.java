package com.ridebokking.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.common.ApiException;
import com.ridebokking.driver.SubscriptionService;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The whole payment service running on the Razorpay adapter (test-mode key) against a local stand-in for Razorpay's
 * API: checkout proof, duplicate verification, wrong signature, retry after a failure, webhook after verification,
 * and a driver subscription paid online. No real Razorpay account or money is involved.
 */
@SpringBootTest(properties = {
        "rb.db.embedded-data-dir=${rb.test.pgdir:.runtime/pgtest}-rzp",
        "rb.db.embedded-template-dir=${rb.test.pgtemplate:D:/DevTools/pgdata/template}",
        "rb.db.embedded-port=0",
        "rb.db.embedded-clean=false",
        "rb.db.embedded-database=ridebokking_rzp",
        "rb.db.embedded-fresh-database=true",
        "rb.geocoding.provider=none",
        "rb.payment.provider=RAZORPAY",
        "rb.payment.razorpay.key-id=rzp_test_flowtest",
        "rb.payment.razorpay.key-secret=" + RazorpayFlowIT.SECRET,
        "rb.payment.razorpay.webhook-secret=" + RazorpayFlowIT.HOOK_SECRET
})
@AutoConfigureMockMvc
@ActiveProfiles("testing")
class RazorpayFlowIT {

    static final String SECRET = "flow-test-key-secret";
    static final String HOOK_SECRET = "flow-test-webhook-secret";
    static final HttpServer RAZORPAY;
    static final Map<String, Long> ORDER_PAISE = new ConcurrentHashMap<>();
    static final AtomicInteger ORDERS = new AtomicInteger();

    static {
        try {
            RAZORPAY = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        RAZORPAY.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String path = ex.getRequestURI().getPath();
            String out;
            int code = 200;
            if ("POST".equals(ex.getRequestMethod()) && path.equals("/v1/orders")) {
                Matcher m = Pattern.compile("\"amount\"\\s*:\\s*(\\d+)").matcher(body);
                String id = "order_F" + ORDERS.incrementAndGet();
                ORDER_PAISE.put(id, m.find() ? Long.parseLong(m.group(1)) : 0L);
                out = "{\"id\":\"" + id + "\",\"status\":\"created\"}";
            } else if (path.startsWith("/v1/payments/pay_")) {
                String order = path.substring("/v1/payments/pay_".length()).replace("/capture", "");
                Long paise = ORDER_PAISE.get(order);
                if (paise == null) { code = 404; out = "{\"error\":{}}"; }
                else out = "{\"id\":\"pay_" + order + "\",\"status\":\"captured\",\"amount\":" + paise + ",\"order_id\":\"" + order + "\"}";
            } else {
                code = 404;
                out = "{\"error\":{}}";
            }
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        RAZORPAY.start();
    }

    @DynamicPropertySource
    static void razorpayAddress(DynamicPropertyRegistry r) {
        r.add("rb.payment.razorpay.base-url", () -> "http://127.0.0.1:" + RAZORPAY.getAddress().getPort());
    }

    @AfterAll
    static void stop() { RAZORPAY.stop(0); }

    @Autowired PaymentService service;
    @Autowired PaymentRepository payments;
    @Autowired UserRepository users;
    @Autowired SubscriptionService subscriptions;
    @Autowired MockMvc mvc;
    @Autowired com.ridebokking.common.settings.SettingsService settings;

    /** The Admin switch starts OFF (V26); these flows run with Razorpay turned ON. */
    @org.junit.jupiter.api.BeforeEach
    void razorpayOn() { settings.update(PaymentService.RAZORPAY_SWITCH, "true", null, "flow test"); }

    @Test
    void adminSwitchOffHidesRazorpayButPaymentsAlreadyStartedStillComplete() {
        Long ref = System.nanoTime();
        Payment started = service.create(customer(), "FLOW_TEST", ref, new BigDecimal("75.00"), "UPI", "flow-" + UUID.randomUUID());
        assertThat(service.razorpayStatus()).containsEntry("switchOn", true).containsEntry("keysConfigured", true)
                .containsEntry("onlineForCustomers", true).containsEntry("testMode", true);
        settings.update(PaymentService.RAZORPAY_SWITCH, "false", null, "flow test");
        try {
            // Customers now see cash only, and a new online payment is refused.
            assertThat(service.enabledMethods()).containsExactly("CASH");
            assertThat(service.providerName()).isEqualTo("NOT_CONFIGURED");
            assertThat(service.razorpayOnline()).isFalse();
            assertThat(service.razorpayStatus()).containsEntry("switchOn", false).containsEntry("keysConfigured", true)
                    .containsEntry("onlineForCustomers", false).doesNotContainKeys("keyId", "keySecret");
            assertThatThrownBy(() -> service.create(customer(), "FLOW_TEST", System.nanoTime(), new BigDecimal("10.00"), "UPI", "flow-" + UUID.randomUUID()))
                    .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).getCode()).isEqualTo("PAYMENT_METHOD_DISABLED");
            // Money the customer already paid is still confirmed (and could be refunded).
            Payment ok = service.verifyAndComplete(started.getPaymentRef(), "pay_" + started.getProviderOrderId(), proof(started), customer());
            assertThat(ok.getStatus()).isEqualTo(Payment.SUCCESS);
        } finally {
            settings.update(PaymentService.RAZORPAY_SWITCH, "true", null, "flow test");
        }
        assertThat(service.enabledMethods()).contains("UPI", "CASH");
    }

    private Long customer() { return users.findByPhone(TestAccounts.CUSTOMER_MALE).orElseThrow().getId(); }

    private static String proof(Payment p) { return RazorpayPaymentGateway.hmacHex(SECRET, p.getProviderOrderId() + "|pay_" + p.getProviderOrderId()); }

    @Test
    void checkoutProofCompletesOnceAndAForgedProofIsRefused() {
        Long ref = System.nanoTime();
        Payment p = service.create(customer(), "FLOW_TEST", ref, new BigDecimal("120.50"), "UPI", "flow-" + UUID.randomUUID());
        assertThat(p.getProvider()).isEqualTo("RAZORPAY");
        assertThat(ORDER_PAISE.get(p.getProviderOrderId())).isEqualTo(12050L);

        assertThatThrownBy(() -> service.verifyAndComplete(p.getPaymentRef(), "pay_" + p.getProviderOrderId(), "forged", customer()))
                .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).getCode()).isEqualTo("PAYMENT_VERIFICATION_FAILED");
        assertThat(payments.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(Payment.CREATED);

        Payment ok = service.verifyAndComplete(p.getPaymentRef(), "pay_" + p.getProviderOrderId(), proof(p), customer());
        assertThat(ok.getStatus()).isEqualTo(Payment.SUCCESS);
        // The app retries (network glitch): same answer, nothing done twice.
        assertThat(service.verifyAndComplete(p.getPaymentRef(), "pay_" + p.getProviderOrderId(), proof(p), customer()).getStatus()).isEqualTo(Payment.SUCCESS);
        // A second payment for the same order is refused.
        assertThatThrownBy(() -> service.create(customer(), "FLOW_TEST", ref, new BigDecimal("120.50"), "UPI", "flow-" + UUID.randomUUID()))
                .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).getCode()).isEqualTo("ALREADY_PAID");
    }

    @Test
    void retryAfterAFailedAttemptAndALateWebhookDoNotDoubleCharge() throws Exception {
        Long ref = System.nanoTime();
        Payment first = service.create(customer(), "FLOW_TEST", ref, new BigDecimal("80.00"), "UPI", "flow-" + UUID.randomUUID());
        service.markFailed(first.getPaymentRef(), "Customer closed checkout", customer());
        Payment second = service.create(customer(), "FLOW_TEST", ref, new BigDecimal("80.00"), "UPI", "flow-" + UUID.randomUUID());
        assertThat(second.getProviderOrderId()).isNotEqualTo(first.getProviderOrderId());
        service.verifyAndComplete(second.getPaymentRef(), "pay_" + second.getProviderOrderId(), proof(second), customer());

        String body = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_" + second.getProviderOrderId()
                + "\",\"order_id\":\"" + second.getProviderOrderId() + "\",\"amount\":8000,\"status\":\"captured\"}}}}";
        mvc.perform(post("/api/public/payments/razorpay/webhook").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Razorpay-Event-Id", "evt_flow_" + ref)
                        .header("X-Razorpay-Signature", RazorpayPaymentGateway.hmacHex(HOOK_SECRET, body)).content(body))
                .andExpect(status().isOk());
        assertThat(payments.findById(second.getId()).orElseThrow().getStatus()).isEqualTo(Payment.SUCCESS);
        assertThat(payments.findById(first.getId()).orElseThrow().getStatus()).isEqualTo(Payment.FAILED);
        assertThat(payments.findByPurposeAndReferenceIdOrderByCreatedAtDesc("FLOW_TEST", ref).stream()
                .filter(x -> Payment.SUCCESS.equals(x.getStatus()))).hasSize(1);
    }

    @Test
    void driverSubscriptionPaidOnlineBecomesActive() {
        Long driver = users.findByPhone(TestAccounts.DRIVER_BIKE).orElseThrow().getId();
        var plan = subscriptions.plansFor("BIKE").stream().filter(pl -> pl.getAmount().signum() > 0).findFirst().orElseThrow();
        Payment p = subscriptions.startPayment(driver, plan.getId(), "UPI", "flow-sub-" + UUID.randomUUID());
        assertThat(p.getProvider()).isEqualTo("RAZORPAY");
        service.verifyAndComplete(p.getPaymentRef(), "pay_" + p.getProviderOrderId(), proof(p), driver);
        assertThat(subscriptions.history(driver).getFirst().getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void appSeesTestModeAndTheKeyIdButNeverTheSecret() throws Exception {
        String token = com.jayway.jsonpath.JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"" + TestAccounts.CUSTOMER_MALE + "\",\"password\":\"" + TestAccounts.PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        String json = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/payments/methods")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.keyId").value("rzp_test_flowtest")).andExpect(jsonPath("$.testMode").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain(SECRET).doesNotContain(HOOK_SECRET);
    }
}
