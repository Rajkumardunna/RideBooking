package com.ridebokking.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ridebokking.config.AppProperties;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Razorpay gateway against a local stand-in of the Razorpay API (no network, no real account). */
class RazorpayPaymentGatewayTest {

    static final String KEY = "rzp_test_abc123";
    static final String SECRET = "test_secret_value";
    HttpServer server;
    final List<String> calls = new ArrayList<>();
    String paymentStatus = "captured";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestMethod() + " " + ex.getRequestURI().getPath();
            calls.add(path + " auth=" + ex.getRequestHeaders().getFirst("Authorization"));
            String body = switch (path) {
                case "POST /v1/orders" -> "{\"id\":\"order_T1\",\"status\":\"created\"}";
                case "GET /v1/payments/pay_T1" -> "{\"id\":\"pay_T1\",\"status\":\"" + paymentStatus + "\",\"amount\":49950,\"order_id\":\"order_T1\"}";
                case "POST /v1/payments/pay_T1/capture" -> "{\"id\":\"pay_T1\",\"status\":\"captured\",\"amount\":49950,\"order_id\":\"order_T1\"}";
                case "POST /v1/payments/pay_T1/refund" -> "{\"id\":\"rfnd_T1\",\"status\":\"pending\"}";
                case "GET /v1/orders/order_T1/payments" -> "{\"items\":[{\"id\":\"pay_F\",\"status\":\"failed\",\"amount\":49950},{\"id\":\"pay_T1\",\"status\":\"captured\",\"amount\":49950}]}";
                default -> null;
            };
            byte[] out = (body == null ? "{\"error\":{\"description\":\"not found\"}}" : body).getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(body == null ? 404 : 200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); }

    RazorpayPaymentGateway gateway(String env, String key) {
        AppProperties props = new AppProperties(env, null, null, null, null, null);
        return new RazorpayPaymentGateway(props, key, SECRET, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    Payment payment() {
        Payment p = new Payment();
        p.setPaymentRef("PAYT1");
        p.setPurpose("BUS_BOOKING");
        p.setAmount(new BigDecimal("499.50"));
        return p;
    }

    @Test
    void liveKeysAreRefusedOutsideProduction() {
        assertThatThrownBy(() -> gateway("dev", "rzp_live_x")).isInstanceOf(IllegalStateException.class).hasMessageContaining("TEST keys");
        assertThatThrownBy(() -> gateway("dev", "")).isInstanceOf(IllegalStateException.class);
        assertThat(gateway("production", "rzp_live_x").testMode()).isFalse();
    }

    @Test
    void orderVerifyRefundAndReconcile() {
        RazorpayPaymentGateway g = gateway("dev", KEY);
        Payment p = payment();
        p.setProviderOrderId(g.createOrder(p));
        assertThat(p.getProviderOrderId()).isEqualTo("order_T1");
        assertThat(calls.get(0)).contains("Basic ");

        String good = RazorpayPaymentGateway.hmacHex(SECRET, "order_T1|pay_T1");
        assertThat(g.verify(p, "pay_T1", "deadbeef")).isFalse();      // forged signature
        assertThat(g.verify(p, "pay_T1", good)).isTrue();             // signature + captured + amount
        paymentStatus = "authorized";
        assertThat(g.verify(p, "pay_T1", good)).isTrue();             // captured on the way
        assertThat(calls).anyMatch(c -> c.startsWith("POST /v1/payments/pay_T1/capture"));
        paymentStatus = "failed";
        assertThat(g.verify(p, "pay_T1", good)).isFalse();

        p.setProviderPaymentId("pay_T1");
        assertThat(g.refund(p, new BigDecimal("100.00"))).isEqualTo("rfnd_T1");
        assertThat(g.refundsAreAsync()).isTrue();
        assertThat(g.capturedPaymentId(p)).contains("pay_T1");
        assertThat(RazorpayPaymentGateway.paise(new BigDecimal("499.50"))).isEqualTo(49950L);
    }
}
