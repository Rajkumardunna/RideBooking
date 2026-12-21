package com.ridebokking.payment;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.payment.PaymentRepositories.RefundRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * All money in and out goes through here.
 * Safety rules:
 *  - Idempotency key: the same request sent twice creates only one payment.
 *  - Only one successful payment per order (purpose + reference).
 *  - The payment row is locked while its status changes, so two callbacks cannot both confirm it.
 *  - Refunds can never be more than what is left to refund.
 *  - Card numbers and CVV never reach this server; the provider's page/SDK collects them.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    public static final Set<String> ALL_METHODS = Set.of("UPI", "DEBIT_CARD", "CREDIT_CARD", "NET_BANKING", "CASH", "WALLET");

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final Optional<PaymentGateway> gateway;
    private final Map<String, PaymentHandler> handlers = new HashMap<>();
    private final SettingsService settings;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, RefundRepository refunds, Optional<PaymentGateway> gateway,
                          ObjectProvider<PaymentHandler> handlerProvider, SettingsService settings, AuditService audit,
                          PlatformTransactionManager txManager) {
        this.tx = new TransactionTemplate(txManager);
        this.payments = payments;
        this.refunds = refunds;
        this.gateway = gateway;
        this.settings = settings;
        this.audit = audit;
        this.handlerProvider = handlerProvider;
    }

    private final ObjectProvider<PaymentHandler> handlerProvider;

    /** Handlers are looked up on first use, so modules may depend on PaymentService without a startup loop. */
    private PaymentHandler handler(String purpose) {
        if (handlers.isEmpty()) {
            synchronized (handlers) {
                if (handlers.isEmpty()) handlerProvider.orderedStream().forEach(h -> handlers.put(h.purpose(), h));
            }
        }
        return handlers.get(purpose);
    }

    /** Admin switch (System Configuration > PAYMENT): Razorpay is offered to customers only while this is true. */
    public static final String RAZORPAY_SWITCH = "payment.razorpay.enabled";

    /**
     * The gateway new online payments may use: none when the gateway is Razorpay and the Admin switch is OFF.
     * Payments already taken keep using {@link #gateway} for verification, webhooks, refunds and reconciliation.
     */
    private Optional<PaymentGateway> onlineGateway() {
        return gateway.filter(g -> !RazorpayPaymentGateway.NAME.equals(g.name()) || settings.getBool(RAZORPAY_SWITCH, false));
    }

    /** True when Razorpay keys are set on the server and the Admin switch is ON. */
    public boolean razorpayOnline() {
        return onlineGateway().map(g -> RazorpayPaymentGateway.NAME.equals(g.name())).orElse(false);
    }

    /** For Admin: switch state and whether the keys are set. Never contains the keys themselves. */
    public Map<String, Object> razorpayStatus() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        Optional<RazorpayPaymentGateway> rzp = gateway.filter(RazorpayPaymentGateway.class::isInstance).map(RazorpayPaymentGateway.class::cast);
        m.put("switchOn", settings.getBool(RAZORPAY_SWITCH, false));
        m.put("keysConfigured", rzp.isPresent());
        m.put("testMode", rzp.map(RazorpayPaymentGateway::testMode).orElse(null));
        m.put("onlineForCustomers", razorpayOnline());
        m.put("provider", providerName());
        return m;
    }

    public Set<String> enabledMethods() {
        String csv = settings.getString("payment.methods.enabled", "UPI,DEBIT_CARD,CREDIT_CARD,NET_BANKING,CASH");
        Set<String> s = Arrays.stream(csv.split(",")).map(String::trim).filter(ALL_METHODS::contains).collect(Collectors.toSet());
        if (!settings.getBool("payment.wallet.enabled", false)) s.remove("WALLET"); // wallet stays off until approved
        // Never offer UPI / cards / net banking when no gateway can take them.
        if (onlineGateway().isEmpty()) s.removeIf(m -> !"CASH".equals(m) && !"WALLET".equals(m));
        return s;
    }

    public String providerName() { return onlineGateway().map(PaymentGateway::name).orElse("NOT_CONFIGURED"); }

    /**
     * Creates (or returns the existing) payment for an order.
     * CASH payments are created with provider CASH and are completed by the driver/staff later.
     */
    @Transactional
    public Payment create(Long userId, String purpose, Long referenceId, BigDecimal amount, String method, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 80) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key header is required (max 80 characters)");
        }
        Optional<Payment> same = payments.findByIdempotencyKey(idempotencyKey);
        if (same.isPresent()) {
            Payment p = same.get();
            if (!p.getUserId().equals(userId) || !p.getPurpose().equals(purpose) || !p.getReferenceId().equals(referenceId)) {
                throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was already used for another payment");
            }
            return p; // same request again: return the first result
        }
        if (!enabledMethods().contains(method)) {
            throw ApiException.badRequest("PAYMENT_METHOD_DISABLED", "This payment method is not available");
        }
        if (amount == null || amount.signum() <= 0) throw ApiException.badRequest("INVALID_AMOUNT", "Amount must be more than zero");
        payments.findFirstByPurposeAndReferenceIdAndStatusIn(purpose, referenceId, List.of(Payment.SUCCESS, Payment.PARTIALLY_REFUNDED))
                .ifPresent(p -> { throw ApiException.conflict("ALREADY_PAID", "This order is already paid"); });
        // Cancel older unpaid attempts for the same order so only one can complete.
        payments.findByPurposeAndReferenceIdOrderByCreatedAtDesc(purpose, referenceId).stream()
                .filter(p -> Payment.CREATED.equals(p.getStatus()))
                .forEach(p -> { p.setStatus(Payment.FAILED); p.setFailureReason("Replaced by a new payment attempt"); p.setUpdatedAt(Instant.now()); });

        Payment p = new Payment();
        p.setPaymentRef(Refs.next("PAY", 10));
        p.setUserId(userId);
        p.setPurpose(purpose);
        p.setReferenceId(referenceId);
        p.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        p.setMethod(method);
        p.setIdempotencyKey(idempotencyKey);
        p.setStatus(Payment.CREATED);
        if ("CASH".equals(method)) {
            p.setProvider("CASH");
        } else {
            PaymentGateway g = onlineGateway().orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PAYMENT_PROVIDER_NOT_CONFIGURED", "Online payment is not available yet"));
            p.setProvider(g.name());
            payments.save(p);
            p.setProviderOrderId(g.createOrder(p));
        }
        return payments.save(p);
    }

    /** Provider callback / app verification. Safe to call many times. */
    @Transactional
    public Payment verifyAndComplete(String paymentRef, String providerPaymentId, String signature, Long callerUserId) {
        Payment p = payments.lockByRef(paymentRef).orElseThrow(() -> ApiException.notFound("Payment"));
        if (callerUserId != null && !p.getUserId().equals(callerUserId)) throw ApiException.notFound("Payment");
        if (Payment.SUCCESS.equals(p.getStatus()) || p.getStatus().contains("REFUNDED")) return p;
        if (!Payment.CREATED.equals(p.getStatus())) {
            throw ApiException.conflict("PAYMENT_NOT_PENDING", "This payment is " + p.getStatus().toLowerCase() + " and cannot be completed");
        }
        PaymentGateway g = gateway.orElseThrow(() -> ApiException.badRequest("PAYMENT_PROVIDER_NOT_CONFIGURED", "Online payment is not available yet"));
        if (!g.verify(p, providerPaymentId, signature)) {
            log.warn("Payment {} verification failed", paymentRef);
            throw ApiException.badRequest("PAYMENT_VERIFICATION_FAILED", "Payment could not be verified");
        }
        p.setProviderPaymentId(providerPaymentId);
        return markSuccess(p);
    }

    /** Cash collected by driver or staff. */
    @Transactional
    public Payment completeCash(String paymentRef, Long actorId) {
        Payment p = payments.lockByRef(paymentRef).orElseThrow(() -> ApiException.notFound("Payment"));
        if (!"CASH".equals(p.getMethod())) throw ApiException.badRequest("NOT_CASH", "This is not a cash payment");
        if (Payment.SUCCESS.equals(p.getStatus())) return p;
        if (!Payment.CREATED.equals(p.getStatus())) throw ApiException.conflict("PAYMENT_NOT_PENDING", "Payment is not pending");
        p.setProviderPaymentId("cash_" + actorId);
        audit.record(actorId, "CASH_COLLECTED", "PAYMENT", p.getId(), null, p.getAmount(), null);
        return markSuccess(p);
    }

    private Payment markSuccess(Payment p) {
        p.setStatus(Payment.SUCCESS);
        p.setUpdatedAt(Instant.now());
        payments.save(p);
        PaymentHandler h = handler(p.getPurpose());
        boolean accepted = h == null || h.onSuccess(p);
        if (!accepted) {
            log.info("Payment {} succeeded but the order could not be completed: full automatic refund", p.getPaymentRef());
            refundInternal(p, p.refundable(), "Order could not be completed after payment (automatic full refund)", null);
        }
        return p;
    }

    @Transactional
    public Payment markFailed(String paymentRef, String reason, Long callerUserId) {
        Payment p = payments.lockByRef(paymentRef).orElseThrow(() -> ApiException.notFound("Payment"));
        if (callerUserId != null && !p.getUserId().equals(callerUserId)) throw ApiException.notFound("Payment");
        if (!Payment.CREATED.equals(p.getStatus())) return p;
        p.setStatus(Payment.FAILED);
        p.setFailureReason(reason);
        p.setUpdatedAt(Instant.now());
        payments.save(p);
        PaymentHandler h = handler(p.getPurpose());
        if (h != null) h.onFailure(p);
        return p;
    }

    /** Refund part or all of a successful payment. */
    @Transactional
    public Refund refund(Long paymentId, BigDecimal amount, String reason, Long actorId) {
        Payment p = payments.lockById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
        return refundInternal(p, amount, reason, actorId);
    }

    private Refund refundInternal(Payment p, BigDecimal amount, String reason, Long actorId) {
        if (!Payment.SUCCESS.equals(p.getStatus()) && !Payment.PARTIALLY_REFUNDED.equals(p.getStatus())) {
            throw ApiException.conflict("NOT_REFUNDABLE", "Only successful payments can be refunded");
        }
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Refund reason is required");
        BigDecimal amt = amount.setScale(2, RoundingMode.HALF_UP);
        if (amt.signum() <= 0) throw ApiException.badRequest("INVALID_AMOUNT", "Refund amount must be more than zero");
        if (amt.compareTo(p.refundable()) > 0) {
            throw ApiException.badRequest("REFUND_TOO_HIGH", "Refund is more than the amount left to refund (" + p.refundable() + ")");
        }
        Refund r = new Refund();
        r.setRefundRef(Refs.next("RFD", 10));
        r.setPaymentId(p.getId());
        r.setAmount(amt);
        r.setReason(reason);
        r.setInitiatedBy(actorId);
        r.setStatus("PROCESSING");
        refunds.save(r);
        try {
            if ("CASH".equals(p.getMethod())) {
                // Cash refunds are paid by support/settlement; recorded as pending for manual completion.
                r.setStatus("PENDING");
            } else {
                PaymentGateway g = gateway.orElseThrow(() -> new IllegalStateException("No payment provider"));
                r.setProviderRefundId(g.refund(p, amt));
                if (g.refundsAreAsync()) {
                    r.setStatus("PROCESSING"); // the provider's refund webhook moves it to COMPLETED or FAILED
                } else {
                    r.setStatus("COMPLETED");
                    r.setProcessedAt(Instant.now());
                }
            }
            p.setRefundedAmount(p.getRefundedAmount().add(amt));
            p.setStatus(p.refundable().signum() == 0 ? Payment.REFUNDED : Payment.PARTIALLY_REFUNDED);
            p.setUpdatedAt(Instant.now());
            payments.save(p);
        } catch (RuntimeException e) {
            r.setStatus("FAILED");
            r.setProcessedAt(Instant.now());
            log.warn("Refund {} failed: {}", r.getRefundRef(), e.getMessage());
        }
        refunds.save(r);
        audit.record(actorId, "REFUND_" + r.getStatus(), "PAYMENT", p.getId(), null, amt, reason);
        return r;
    }

    /**
     * Admin marks a PENDING (cash) or FAILED (provider error) refund as paid outside the gateway (gap C6).
     * Accounting rule: payments.refunded_amount counts PENDING and COMPLETED refunds. A PENDING refund was already
     * counted when it was created; a FAILED one was not, so it is counted now, with the payment row locked and only
     * if that much is still refundable. The payment status (PARTIALLY_REFUNDED / REFUNDED) follows.
     */
    @Transactional
    public Refund completeManualRefund(Long refundId, Long actorId, String note) {
        if (note == null || note.isBlank()) throw ApiException.badRequest("NOTE_REQUIRED", "Write how the refund was paid (for example the bank reference)");
        Refund r = refunds.findById(refundId).orElseThrow(() -> ApiException.notFound("Refund"));
        Payment p = payments.lockById(r.getPaymentId()).orElseThrow(() -> ApiException.notFound("Payment"));
        r = refunds.findById(refundId).orElseThrow(); // re-read after the payment lock
        if (!"PENDING".equals(r.getStatus()) && !"FAILED".equals(r.getStatus())) {
            throw ApiException.conflict("REFUND_NOT_PENDING", "Refund is already " + r.getStatus());
        }
        String old = r.getStatus();
        if ("FAILED".equals(old)) {
            if (r.getAmount().compareTo(p.refundable()) > 0) {
                throw ApiException.conflict("REFUND_TOO_HIGH", "Only " + p.refundable() + " is left to refund on this payment");
            }
            p.setRefundedAmount(p.getRefundedAmount().add(r.getAmount()));
        }
        p.setStatus(p.refundable().signum() == 0 ? Payment.REFUNDED : Payment.PARTIALLY_REFUNDED);
        p.setUpdatedAt(Instant.now());
        payments.save(p);
        r.setStatus("COMPLETED");
        r.setProcessedAt(Instant.now());
        audit.record(actorId, "REFUND_MANUAL_COMPLETE", "REFUND", r.getId(), old, "COMPLETED", note.trim());
        return refunds.save(r);
    }

    // ---------------- Provider events (webhooks) and reconciliation ----------------

    /** Provider says the order's money was captured (signed webhook). Safe to repeat. */
    @Transactional
    public Optional<Payment> providerCaptured(String providerOrderId, String providerPaymentId, long amountPaise) {
        Optional<Payment> found = payments.lockByProviderOrderId(providerOrderId);
        if (found.isEmpty()) return found;
        Payment p = found.get();
        if (!Payment.CREATED.equals(p.getStatus())) {
            if (Payment.FAILED.equals(p.getStatus())) {
                // Money arrived after we gave up on this attempt: never keep it silently.
                log.warn("Payment {} captured after it was marked failed: needs review/refund", p.getPaymentRef());
                audit.record(null, "PAYMENT_CAPTURED_AFTER_FAILURE", "PAYMENT", p.getId(), p.getStatus(), providerPaymentId, null);
            }
            return found;
        }
        if (amountPaise != p.getAmount().movePointRight(2).longValue()) {
            log.warn("Payment {} captured with a different amount: ignored", p.getPaymentRef());
            audit.record(null, "PAYMENT_AMOUNT_MISMATCH", "PAYMENT", p.getId(), p.getAmount(), amountPaise, null);
            return found;
        }
        p.setProviderPaymentId(providerPaymentId);
        return Optional.of(markSuccess(p));
    }

    /** Provider says the attempt failed. A later successful attempt for the same order is still possible. */
    @Transactional
    public Optional<Payment> providerFailed(String providerOrderId, String reason) {
        Optional<Payment> found = payments.lockByProviderOrderId(providerOrderId);
        found.filter(p -> Payment.CREATED.equals(p.getStatus()))
                .ifPresent(p -> markFailed(p.getPaymentRef(), reason == null ? "Payment failed at the provider" : reason, null));
        return found;
    }

    /** Provider finished (processed=true) or rejected (false) an asynchronous refund. Safe to repeat. */
    @Transactional
    public Optional<Refund> providerRefundResult(String providerRefundId, boolean processed, String reason) {
        Optional<Refund> found = refunds.findByProviderRefundId(providerRefundId);
        if (found.isEmpty()) return found;
        Refund r = found.get();
        Payment p = payments.lockById(r.getPaymentId()).orElseThrow();
        r = refunds.findById(r.getId()).orElseThrow();
        if (!"PROCESSING".equals(r.getStatus()) && !"PENDING".equals(r.getStatus())) return Optional.of(r);
        if (processed) {
            r.setStatus("COMPLETED");
        } else {
            r.setStatus("FAILED");
            // The money did not go back: it is refundable again (Super Admin can retry or complete it manually).
            p.setRefundedAmount(p.getRefundedAmount().subtract(r.getAmount()).max(BigDecimal.ZERO));
            p.setStatus(p.getRefundedAmount().signum() == 0 ? Payment.SUCCESS : Payment.PARTIALLY_REFUNDED);
            p.setUpdatedAt(Instant.now());
            payments.save(p);
        }
        r.setProcessedAt(Instant.now());
        audit.record(null, "REFUND_" + r.getStatus(), "REFUND", r.getId(), "PROCESSING", r.getStatus(), reason);
        return Optional.of(refunds.save(r));
    }

    /**
     * Asks the provider whether money was captured for an unfinished online payment (missed webhook, app closed
     * after paying). Returns true when the payment was completed here.
     */
    boolean reconcileWithProvider(Payment p) {
        if (gateway.isEmpty() || "CASH".equals(p.getMethod()) || p.getProviderOrderId() == null) return false;
        Optional<String> captured;
        try {
            captured = gateway.get().capturedPaymentId(p);
        } catch (RuntimeException e) {
            log.warn("Could not ask the provider about payment {}: {}", p.getPaymentRef(), e.getMessage());
            throw e;
        }
        if (captured.isEmpty()) return false;
        tx.executeWithoutResult(s -> providerCaptured(p.getProviderOrderId(), captured.get(), p.getAmount().movePointRight(2).longValue()));
        return true;
    }

    /** Payments not completed within the timeout become FAILED, so held seats are released. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void expireStalePayments() {
        int minutes = settings.getInt("payment.timeout.minutes", 15);
        for (Payment p : payments.findByStatusAndCreatedAtBefore(Payment.CREATED, Instant.now().minus(Duration.ofMinutes(minutes)))) {
            if ("CASH".equals(p.getMethod())) continue; // cash is collected at the end of the ride
            try {
                // Never fail a payment the provider already captured.
                if (reconcileWithProvider(p)) continue;
                tx.executeWithoutResult(s -> markFailed(p.getPaymentRef(), "Payment not completed in time", null));
            } catch (RuntimeException e) {
                log.warn("Could not expire payment {}: {}", p.getPaymentRef(), e.getMessage());
            }
        }
    }

    public BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
