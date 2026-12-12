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

    public Set<String> enabledMethods() {
        String csv = settings.getString("payment.methods.enabled", "UPI,DEBIT_CARD,CREDIT_CARD,NET_BANKING,CASH");
        Set<String> s = Arrays.stream(csv.split(",")).map(String::trim).filter(ALL_METHODS::contains).collect(Collectors.toSet());
        if (!settings.getBool("payment.wallet.enabled", false)) s.remove("WALLET"); // wallet stays off until approved
        return s;
    }

    public String providerName() { return gateway.map(PaymentGateway::name).orElse("NOT_CONFIGURED"); }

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
            PaymentGateway g = gateway.orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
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
                r.setStatus("COMPLETED");
                r.setProcessedAt(Instant.now());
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

    /** Admin marks a pending (cash) refund as paid. */
    @Transactional
    public Refund completeManualRefund(Long refundId, Long actorId, String note) {
        Refund r = refunds.findById(refundId).orElseThrow(() -> ApiException.notFound("Refund"));
        if (!"PENDING".equals(r.getStatus()) && !"FAILED".equals(r.getStatus())) {
            throw ApiException.conflict("REFUND_NOT_PENDING", "Refund is already " + r.getStatus());
        }
        String old = r.getStatus();
        r.setStatus("COMPLETED");
        r.setProcessedAt(Instant.now());
        audit.record(actorId, "REFUND_MANUAL_COMPLETE", "REFUND", r.getId(), old, "COMPLETED", note);
        return refunds.save(r);
    }

    /** Payments not completed within the timeout become FAILED, so held seats are released. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void expireStalePayments() {
        int minutes = settings.getInt("payment.timeout.minutes", 15);
        for (Payment p : payments.findByStatusAndCreatedAtBefore(Payment.CREATED, Instant.now().minus(Duration.ofMinutes(minutes)))) {
            if ("CASH".equals(p.getMethod())) continue; // cash is collected at the end of the ride
            try {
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
