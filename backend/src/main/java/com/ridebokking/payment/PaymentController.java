package com.ridebokking.payment;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.config.AppProperties;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.payment.PaymentRepositories.RefundRepository;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

/**
 * Payment status for the customer. Orders (bookings, rides ...) create payments through their own
 * module APIs; this controller completes, fails and lists them.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService service;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final AppProperties props;
    private final org.springframework.beans.factory.ObjectProvider<RazorpayPaymentGateway> razorpay;

    public PaymentController(PaymentService service, PaymentRepository payments, RefundRepository refunds, AppProperties props,
                             org.springframework.beans.factory.ObjectProvider<RazorpayPaymentGateway> razorpay) {
        this.razorpay = razorpay;
        this.service = service;
        this.payments = payments;
        this.refunds = refunds;
        this.props = props;
    }

    public record VerifyRequest(@NotBlank String providerPaymentId, @NotBlank String signature) {}
    public record SandboxRequest(boolean success, String failureReason) {}
    public record PaymentView(Payment payment, List<Refund> refunds) {}

    /**
     * What the checkout may offer. For Razorpay, keyId is the public key the checkout needs (not a secret) and
     * testMode tells the app to show "Test payment – no real money".
     */
    @GetMapping("/methods")
    public Map<String, Object> methods() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("methods", service.enabledMethods());
        m.put("provider", service.providerName());
        m.put("sandbox", "SANDBOX_SIMULATOR".equals(service.providerName()));
        if (service.razorpayOnline()) razorpay.ifAvailable(g -> { m.put("keyId", g.keyId()); m.put("testMode", g.testMode()); });
        return m;
    }

    @GetMapping
    public Page<Payment> mine(@RequestParam(defaultValue = "0") int page) {
        return payments.findByUserIdOrderByCreatedAtDesc(CurrentUser.id(), PageRequest.of(page, 30));
    }

    @GetMapping("/{ref}")
    public PaymentView get(@PathVariable String ref) {
        Payment p = payments.findByPaymentRef(ref).filter(x -> x.getUserId().equals(CurrentUser.id()))
                .orElseThrow(() -> ApiException.notFound("Payment"));
        return new PaymentView(p, refunds.findByPaymentIdOrderByCreatedAtDesc(p.getId()));
    }

    /** Real gateway flow: the app sends the provider's payment id and signature after checkout. */
    @PostMapping("/{ref}/verify")
    public Payment verify(@PathVariable String ref, @Valid @RequestBody VerifyRequest req) {
        return service.verifyAndComplete(ref, req.providerPaymentId(), req.signature(), CurrentUser.id());
    }

    @PostMapping("/{ref}/cancel")
    public Payment cancel(@PathVariable String ref) {
        return service.markFailed(ref, "Cancelled by customer", CurrentUser.id());
    }

    /**
     * TESTING and DEV only: plays the part of the payment provider. "success=true" sends the same proof a
     * real provider would. Answers 404 in production and whenever the provider is not SANDBOX_SIMULATOR.
     */
    @PostMapping("/{ref}/sandbox/complete")
    public Payment sandboxComplete(@PathVariable String ref, @RequestBody SandboxRequest req) {
        if (!props.isNonProduction() || !"SANDBOX_SIMULATOR".equals(service.providerName())) {
            throw ApiException.notFound("Endpoint");
        }
        if (req.success()) {
            return service.verifyAndComplete(ref, "sbx_pay_" + Refs.token(9), "SANDBOX-OK", CurrentUser.id());
        }
        return service.markFailed(ref, req.failureReason() == null ? "Payment failed (sandbox)" : req.failureReason(), CurrentUser.id());
    }

    static final Set<String> STATUSES = Set.of("CREATED", "SUCCESS", "FAILED", "REFUNDED", "PARTIALLY_REFUNDED");
}
