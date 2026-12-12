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

    public PaymentController(PaymentService service, PaymentRepository payments, RefundRepository refunds, AppProperties props) {
        this.service = service;
        this.payments = payments;
        this.refunds = refunds;
        this.props = props;
    }

    public record VerifyRequest(@NotBlank String providerPaymentId, @NotBlank String signature) {}
    public record SandboxRequest(boolean success, String failureReason) {}
    public record PaymentView(Payment payment, List<Refund> refunds) {}

    @GetMapping("/methods")
    public Map<String, Object> methods() {
        return Map.of("methods", service.enabledMethods(), "provider", service.providerName(), "sandbox", "SANDBOX_SIMULATOR".equals(service.providerName()));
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
     * TESTING ONLY: plays the part of the payment provider. "success=true" sends the same proof a
     * real provider would. Not available in production.
     */
    @PostMapping("/{ref}/sandbox/complete")
    public Payment sandboxComplete(@PathVariable String ref, @RequestBody SandboxRequest req) {
        if (!props.isTesting() || !"SANDBOX_SIMULATOR".equals(service.providerName())) {
            throw ApiException.notFound("Endpoint");
        }
        if (req.success()) {
            return service.verifyAndComplete(ref, "sbx_pay_" + Refs.token(9), "SANDBOX-OK", CurrentUser.id());
        }
        return service.markFailed(ref, req.failureReason() == null ? "Payment failed (sandbox)" : req.failureReason(), CurrentUser.id());
    }

    static final Set<String> STATUSES = Set.of("CREATED", "SUCCESS", "FAILED", "REFUNDED", "PARTIALLY_REFUNDED");
}
