package com.ridebokking.payment;

import com.ridebokking.common.ApiException;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.payment.PaymentRepositories.RefundRepository;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Admin: payments, refunds and daily reconciliation. */
@RestController
@RequestMapping("/api/admin/payments")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
public class AdminPaymentController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final PaymentService service;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final AdminScope scope;

    public AdminPaymentController(PaymentService service, PaymentRepository payments, RefundRepository refunds, AdminScope scope) {
        this.service = service;
        this.payments = payments;
        this.refunds = refunds;
        this.scope = scope;
    }

    public record RefundRequest(@NotNull @DecimalMin("0.01") BigDecimal amount, @NotBlank String reason) {}
    public record NoteRequest(String note) {}

    @GetMapping
    public Page<Payment> list(@RequestParam(required = false) String status, @RequestParam(required = false) String purpose,
                              @RequestParam(defaultValue = "0") int page) {
        return payments.search(blankToNull(status), blankToNull(purpose), !scope.isCityLimited(), scope.queryCities(), PageRequest.of(page, 50));
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable Long id) {
        Payment p = payments.findById(id).orElseThrow(() -> ApiException.notFound("Payment"));
        scope.checkUser(p.getUserId());
        return Map.of("payment", p, "refunds", refunds.findByPaymentIdOrderByCreatedAtDesc(id));
    }

    /** Manual refund. Only Super Admin can move money out. Reason is required and audited. */
    @PostMapping("/{id}/refund")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Refund refund(@PathVariable Long id, @Valid @RequestBody RefundRequest req) {
        return service.refund(id, req.amount(), "Admin: " + req.reason(), CurrentUser.id());
    }

    @GetMapping("/refunds")
    public Page<Refund> refunds(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        if (scope.isCityLimited()) {
            return refunds.searchInCities(blankToNull(status), false, scope.queryCities(), PageRequest.of(page, 50));
        }
        return status == null || status.isBlank()
                ? refunds.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50))
                : refunds.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(page, 50));
    }

    @PostMapping("/refunds/{refundId}/complete")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Refund completeRefund(@PathVariable Long refundId, @RequestBody NoteRequest req) {
        return service.completeManualRefund(refundId, CurrentUser.id(), req.note());
    }

    /**
     * Reconciliation for one day (India time): totals by status, refunds completed, and payments
     * still waiting for more than 30 minutes (to check with the provider dashboard).
     */
    /** Razorpay switch and "keys configured: yes/no" for System Configuration. The keys are never sent. */
    @GetMapping("/razorpay-status")
    public Map<String, Object> razorpayStatus() {
        return service.razorpayStatus();
    }

    @GetMapping("/reconciliation")
    public Map<String, Object> reconciliation(@RequestParam(required = false) LocalDate date) {
        scope.requireAllCities(); // platform money totals: not for a city-limited Support Admin
        LocalDate d = date == null ? LocalDate.now(IST) : date;
        Instant from = d.atStartOfDay(IST).toInstant();
        Instant to = d.plusDays(1).atStartOfDay(IST).toInstant();
        List<Map<String, Object>> byStatus = new ArrayList<>();
        for (Object[] row : payments.summary(from, to)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("status", row[0]);
            m.put("count", row[1]);
            m.put("amount", row[2]);
            m.put("refunded", row[3]);
            byStatus.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", d);
        out.put("provider", service.providerName());
        out.put("byStatus", byStatus);
        out.put("refundsCompleted", refunds.completedBetween(from, to));
        out.put("stalePending", payments.findByStatusAndCreatedAtBefore(Payment.CREATED, Instant.now().minus(Duration.ofMinutes(30))));
        return out;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
