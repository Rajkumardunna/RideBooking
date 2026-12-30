package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operator analytics, operator settlements, corporate accounts and the insurance partner list. */
@Service
public class BusBusinessService {

    private final BusStatsRepository stats;
    private final OperatorRepository operators;
    private final SettlementRepository settlements;
    private final CorporateAccountRepository corpAccounts;
    private final CorporateMemberRepository corpMembers;
    private final BookingRepository bookings;
    private final InsurancePartnerRepository insurers;
    private final UserRepository users;
    private final SettingsService settings;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private OutsideSeatSaleRepository outsideSales;
    @org.springframework.beans.factory.annotation.Autowired
    private OperatorApiKeyRepository apiKeys;

    public BusBusinessService(BusStatsRepository stats, OperatorRepository operators, SettlementRepository settlements,
                              CorporateAccountRepository corpAccounts, CorporateMemberRepository corpMembers, BookingRepository bookings,
                              InsurancePartnerRepository insurers, UserRepository users, SettingsService settings, AuditService audit) {
        this.stats = stats;
        this.operators = operators;
        this.settlements = settlements;
        this.corpAccounts = corpAccounts;
        this.corpMembers = corpMembers;
        this.bookings = bookings;
        this.insurers = insurers;
        this.users = users;
        this.settings = settings;
        this.audit = audit;
    }

    // ---------------- analytics ----------------

    public record RoutePerf(Long routeId, String from, String to, long trips, long ticketsSold, BigDecimal revenue) {}

    public record Analytics(Long operatorId, String operatorName, LocalDate from, LocalDate to, long bookings, BigDecimal revenue,
                            long cancelledTickets, BigDecimal refunds, BigDecimal netRevenue, BigDecimal ratingAvg, int ratingCount,
                            double occupancyPercent, double onTimePercent, long departedTrips, List<RoutePerf> routes) {}

    public Analytics analytics(Long operatorId, LocalDate from, LocalDate to) {
        LocalDate f = from == null ? LocalDate.now(PricingService.IST).minusDays(30) : from;
        LocalDate t = to == null ? LocalDate.now(PricingService.IST).plusDays(30) : to;
        Instant s = f.atStartOfDay(PricingService.IST).toInstant();
        Instant e = t.plusDays(1).atStartOfDay(PricingService.IST).toInstant();
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        BigDecimal gross = stats.grossPaid(operatorId, s, e);
        BigDecimal refunds = stats.refunds(operatorId, s, e);
        Object[] occ = stats.occupancy(operatorId, s, e).get(0);
        Object[] ot = stats.onTime(operatorId, s, e).get(0);
        double occupancy = pct(occ[0], occ[1]);
        double onTime = pct(ot[0], ot[1]);
        List<RoutePerf> routes = stats.routePerformance(operatorId, s, e).stream()
                .map(r -> new RoutePerf(((Number) r[0]).longValue(), (String) r[1], (String) r[2], ((Number) r[3]).longValue(),
                        ((Number) r[4]).longValue(), new BigDecimal(r[5].toString()))).toList();
        return new Analytics(operatorId, op.getName(), f, t, stats.bookings(operatorId, s, e), gross, stats.cancelledTickets(operatorId, s, e),
                refunds, gross.subtract(refunds), op.getRatingAvg(), op.getRatingCount(), occupancy, onTime, ((Number) ot[1]).longValue(), routes);
    }

    private static double pct(Object a, Object b) {
        long x = ((Number) a).longValue(), y = ((Number) b).longValue();
        return y == 0 ? 0 : Math.round(x * 1000.0 / y) / 10.0;
    }

    public List<Analytics> allOperators(LocalDate from, LocalDate to) {
        return operators.findAllByOrderByCreatedAtDesc().stream().filter(o -> !BusOperator.PENDING.equals(o.getStatus()))
                .map(o -> analytics(o.getId(), from, to)).toList();
    }

    // ---------------- convenience fee + GST report ----------------

    /**
     * RideBooking's own convenience fee, GST on it and GST on ticket fares, for bookings paid in the period (IST dates).
     * Not part of any settlement. netCgst + netSgst + netIgst + netUnsplitGst = netGst + netTicketGst.
     */
    public record FeeReport(LocalDate from, LocalDate to, long bookings, BigDecimal feeCollected, BigDecimal gstCollected,
                            BigDecimal feeRefunded, BigDecimal gstRefunded, BigDecimal netFee, BigDecimal netGst,
                            BigDecimal ticketGstCollected, BigDecimal ticketGstRefunded, BigDecimal netTicketGst,
                            BigDecimal netCgst, BigDecimal netSgst, BigDecimal netIgst, BigDecimal netUnsplitGst) {}

    public FeeReport feeReport(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(PricingService.IST);
        LocalDate f = from == null ? today.withDayOfMonth(1) : from;
        LocalDate t = to == null ? today : to;
        if (t.isBefore(f)) throw ApiException.badRequest("VALIDATION_FAILED", "From date must be on or before To date");
        Instant s = f.atStartOfDay(PricingService.IST).toInstant(), e = t.plusDays(1).atStartOfDay(PricingService.IST).toInstant();
        Object[] c = stats.feeCollected(s, e).get(0);
        Object[] r = stats.feeRefunded(s, e).get(0);
        BigDecimal fee = dec(c[1]), gst = dec(c[2]), refundedAll = dec(r[0]), gstRefunded = dec(r[1]);
        BigDecimal feeRefunded = refundedAll.subtract(gstRefunded);
        BigDecimal ticketGst = BigDecimal.ZERO.setScale(2), ticketGstRefunded = ticketGst;
        Map<String, BigDecimal> bySplit = new java.util.HashMap<>();
        for (Object[] x : stats.gstBySplit(s, e)) { // [fee split, ticket split, fee GST kept, ticket GST, ticket GST refunded]
            BigDecimal tg = dec(x[3]), tr = dec(x[4]);
            ticketGst = ticketGst.add(tg);
            ticketGstRefunded = ticketGstRefunded.add(tr);
            bySplit.merge(String.valueOf(x[0]), dec(x[2]), BigDecimal::add);
            bySplit.merge(String.valueOf(x[1]), tg.subtract(tr), BigDecimal::add);
        }
        BigDecimal zero = BigDecimal.ZERO.setScale(2), both = bySplit.getOrDefault(ConvenienceFees.CGST_SGST, zero);
        BigDecimal cgst = both.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        return new FeeReport(f, t, ((Number) c[0]).longValue(), fee, gst, feeRefunded, gstRefunded, fee.subtract(feeRefunded), gst.subtract(gstRefunded),
                ticketGst, ticketGstRefunded, ticketGst.subtract(ticketGstRefunded), cgst, both.subtract(cgst),
                bySplit.getOrDefault(ConvenienceFees.IGST, zero), bySplit.getOrDefault(ConvenienceFees.SINGLE, zero));
    }

    private static BigDecimal dec(Object o) {
        return (o instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(o))).setScale(2, RoundingMode.HALF_UP);
    }

    // ---------------- settlements ----------------

    /**
     * Settlement for trips that departed in the period: money paid for tickets minus refunds, plus birthday discounts
     * that RideBooking pays, minus the monthly fee per bus and any commission. The bank transfer itself is outside the app (no payout provider yet).
     */
    @Transactional
    public OperatorSettlement generate(Long operatorId, LocalDate from, LocalDate to, Long actorId) {
        if (from == null || to == null || to.isBefore(from)) throw ApiException.badRequest("VALIDATION_FAILED", "Valid from/to dates are required");
        if (!to.isBefore(LocalDate.now(PricingService.IST))) throw ApiException.badRequest("PERIOD_NOT_OVER", "Settle only periods that have ended");
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        if (settlements.findByOperatorIdAndPeriodStartAndPeriodEnd(operatorId, from, to).isPresent()) {
            throw ApiException.conflict("SETTLEMENT_EXISTS", "This period is already settled");
        }
        Instant s = from.atStartOfDay(PricingService.IST).toInstant();
        Instant e = to.plusDays(1).atStartOfDay(PricingService.IST).toInstant();
        BigDecimal gross = stats.grossPaid(operatorId, s, e);
        BigDecimal refunds = stats.refunds(operatorId, s, e);
        BigDecimal birthdayTopup = stats.birthdayTopup(operatorId, s, e);
        BigDecimal kept = gross.subtract(refunds).add(birthdayTopup);
        Fees fees = fees(op);
        // Trips of buses in their launch-offer months carry no commission.
        BigDecimal launchFree = stats.launchFree(operatorId, s, e);
        BigDecimal commission = kept.subtract(launchFree).multiply(fees.commissionPercent()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        long outside = outsideSales.chargeable(operatorId, s, e);
        BigDecimal outsideFee = fees.outsideSeatFee().multiply(BigDecimal.valueOf(outside)).setScale(2, RoundingMode.HALF_UP);
        long apiDays = apiKeyDays(operatorId, from, to);
        BigDecimal apiFee = fees.monthlyApiFee().multiply(BigDecimal.valueOf(apiDays)).divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        LocalDate feeFrom = busFeeFrom();
        LocalDate first = from.isBefore(feeFrom) ? feeFrom : from;
        long busDays = fees.monthlyBusFee().signum() == 0 || first.isAfter(to) ? 0 : stats.busFeeDays(operatorId, first, to, s, e);
        BigDecimal busFee = fees.monthlyBusFee().multiply(BigDecimal.valueOf(busDays)).divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        OperatorSettlement st = new OperatorSettlement();
        st.setOperatorId(operatorId);
        st.setPeriodStart(from);
        st.setPeriodEnd(to);
        st.setGrossAmount(gross);
        st.setRefundAmount(refunds);
        st.setCommissionAmount(commission);
        st.setCommissionPercent(fees.commissionPercent());
        st.setOutsideSeats((int) outside);
        st.setOutsideSeatFee(outsideFee);
        st.setApiFee(apiFee);
        st.setBirthdayTopup(birthdayTopup);
        st.setLaunchFreeAmount(launchFree);
        st.setBusFee(busFee);
        st.setBusFeeDays((int) busDays);
        // Negative = the operator owes RideBooking (it sold more outside than on RideBooking).
        st.setNetAmount(kept.subtract(commission).subtract(outsideFee).subtract(apiFee).subtract(busFee));
        settlements.save(st);
        audit.record(actorId, "OPERATOR_SETTLEMENT_CREATED", "OPERATOR_SETTLEMENT", st.getId(), null, "net=" + st.getNetAmount(), null);
        return st;
    }

    /** What an operator pays RideBooking: a monthly fee per bus, commission % on RideBooking sales, a fee per seat sold outside, a monthly API fee. */
    public record Fees(BigDecimal commissionPercent, boolean ownCommission, BigDecimal outsideSeatFee, BigDecimal monthlyApiFee,
                       BigDecimal monthlyBusFee) {}

    public Fees fees(BusOperator op) {
        BigDecimal system = settings.getDecimal("bus.commission.percent", BigDecimal.ZERO);
        return new Fees(op.getCommissionPercent() != null ? op.getCommissionPercent() : system, op.getCommissionPercent() != null,
                settings.getDecimal("bus.partner.outside_seat_fee", BigDecimal.ZERO), settings.getDecimal("bus.partner.monthly_fee", BigDecimal.ZERO),
                settings.getDecimal(com.ridebokking.launch.LaunchOffers.BUS_FEE, BigDecimal.ZERO));
    }

    /** Days before this date never carry the monthly fee per bus. */
    private LocalDate busFeeFrom() {
        try {
            return LocalDate.parse(settings.getString("bus.subscription.from", "-"));
        } catch (java.time.DateTimeException ex) {
            return LocalDate.MIN;
        }
    }

    /** Days of the period on which the operator had at least one active Partner API key. */
    long apiKeyDays(Long operatorId, LocalDate from, LocalDate to) {
        List<OperatorApiKey> keys = apiKeys.findByOperatorIdOrderByCreatedAtDesc(operatorId);
        long days = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            Instant ds = d.atStartOfDay(PricingService.IST).toInstant(), de = d.plusDays(1).atStartOfDay(PricingService.IST).toInstant();
            if (keys.stream().anyMatch(k -> k.getCreatedAt().isBefore(de) && (k.getRevokedAt() == null || k.getRevokedAt().isAfter(ds)))) days++;
        }
        return days;
    }

    /** Super Admin: this operator's own commission %, or null for the system rate. Applies to settlements made from now on. */
    @Transactional
    public BusOperator setCommission(Long operatorId, BigDecimal percent, String reason, Long actorId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        if (percent != null && (percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(50)) > 0)) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Commission must be between 0 and 50 %");
        }
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        BigDecimal old = op.getCommissionPercent();
        op.setCommissionPercent(percent == null ? null : percent.setScale(2, RoundingMode.HALF_UP));
        operators.save(op);
        audit.record(actorId, "OPERATOR_COMMISSION_SET", "BUS_OPERATOR", operatorId, old == null ? "system" : old.toPlainString(),
                percent == null ? "system" : op.getCommissionPercent().toPlainString(), reason);
        return op;
    }

    /** Super Admin: whether this operator charges its own GST (then no ticket GST is added on its buses). New bookings only. */
    @Transactional
    public BusOperator setChargesOwnGst(Long operatorId, boolean ownGst, String reason, Long actorId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        boolean old = op.isChargesOwnGst();
        op.setChargesOwnGst(ownGst);
        operators.save(op);
        audit.record(actorId, "OPERATOR_GST_SET", "BUS_OPERATOR", operatorId, String.valueOf(old), String.valueOf(ownGst), reason);
        return op;
    }

    @Transactional
    public OperatorSettlement setSettlementStatus(Long id, String status, String note, Long actorId) {
        if (!Set.of("PROCESSING", "COMPLETED", "FAILED").contains(status)) throw ApiException.badRequest("INVALID_STATUS", "PROCESSING, COMPLETED or FAILED");
        OperatorSettlement st = settlements.findById(id).orElseThrow(() -> ApiException.notFound("Settlement"));
        if ("COMPLETED".equals(st.getStatus())) throw ApiException.conflict("SETTLEMENT_DONE", "Settlement is already completed");
        String old = st.getStatus();
        st.setStatus(status);
        st.setNote(note);
        if (!"PROCESSING".equals(status)) st.setProcessedAt(Instant.now());
        audit.record(actorId, "OPERATOR_SETTLEMENT_" + status, "OPERATOR_SETTLEMENT", id, old, status, note);
        return settlements.save(st);
    }

    public List<OperatorSettlement> settlements(Long operatorId) {
        return operatorId == null ? settlements.findAllByOrderByCreatedAtDesc() : settlements.findByOperatorIdOrderByPeriodStartDesc(operatorId);
    }

    // ---------------- corporate ----------------

    public record CorporateRequest(String name, String gstNumber, String billingEmail, BigDecimal discountPercent, Boolean active, String reason) {}

    @Transactional
    public CorporateAccount saveCorporate(Long id, CorporateRequest r, Long actorId) {
        CorporateAccount a = id == null ? new CorporateAccount() : corpAccounts.findById(id).orElseThrow(() -> ApiException.notFound("Corporate account"));
        if (r.name() != null) a.setName(r.name().trim());
        if (r.gstNumber() != null) a.setGstNumber(r.gstNumber());
        if (r.billingEmail() != null) a.setBillingEmail(r.billingEmail());
        if (r.discountPercent() != null) {
            if (r.discountPercent().signum() < 0 || r.discountPercent().compareTo(BigDecimal.valueOf(50)) > 0) {
                throw ApiException.badRequest("INVALID_DISCOUNT", "Corporate discount must be 0-50%");
            }
            a.setDiscountPercent(r.discountPercent());
        }
        if (r.active() != null) a.setActive(r.active());
        if (a.getName() == null || a.getName().isBlank()) throw ApiException.badRequest("VALIDATION_FAILED", "Name is required");
        corpAccounts.save(a);
        audit.record(actorId, id == null ? "CORPORATE_CREATED" : "CORPORATE_UPDATED", "CORPORATE_ACCOUNT", a.getId(), null,
                a.getName() + " discount=" + a.getDiscountPercent() + " active=" + a.isActive(), r.reason());
        return a;
    }

    @Transactional
    public CorporateMember addMember(Long accountId, String phone, String role, Long actorId) {
        corpAccounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Corporate account"));
        Long userId = users.findByPhone(phone == null ? "" : phone.trim()).orElseThrow(() -> ApiException.badRequest("USER_NOT_FOUND", "No account with this mobile number")).getId();
        CorporateMember m = corpMembers.findByAccountId(accountId).stream().filter(x -> x.getUserId().equals(userId)).findFirst().orElseGet(CorporateMember::new);
        m.setAccountId(accountId);
        m.setUserId(userId);
        m.setMemberRole("ADMIN".equals(role) ? "ADMIN" : "EMPLOYEE");
        m.setActive(true);
        corpMembers.save(m);
        audit.record(actorId, "CORPORATE_MEMBER_ADDED", "CORPORATE_ACCOUNT", accountId, null, userId + ":" + m.getMemberRole(), null);
        return m;
    }

    public List<CorporateAccount> corporates() { return corpAccounts.findAll(); }

    public List<CorporateAccount> myCorporates(Long userId) {
        return corpMembers.findByUserIdAndActiveTrue(userId).stream().map(m -> corpAccounts.findById(m.getAccountId()).orElse(null))
                .filter(Objects::nonNull).filter(CorporateAccount::isActive).toList();
    }

    public record InvoiceLine(String bookingRef, Long employeeUserId, String status, BigDecimal amount, BigDecimal discount,
                              BigDecimal refunded, Instant confirmedAt) {}
    public record Invoice(Long accountId, String accountName, String gstNumber, List<InvoiceLine> lines, BigDecimal totalCharged,
                          BigDecimal totalRefunded, BigDecimal net) {}

    /** Corporate invoice / report: all bookings charged to the account. Corporate ADMIN members or platform admins. */
    public Invoice invoice(Long accountId, Long viewerUserId, boolean platformAdmin) {
        CorporateAccount a = corpAccounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Corporate account"));
        if (!platformAdmin) {
            CorporateMember m = corpMembers.findByAccountIdAndUserIdAndActiveTrue(accountId, viewerUserId).orElseThrow(() -> ApiException.notFound("Corporate account"));
            if (!"ADMIN".equals(m.getMemberRole())) throw ApiException.forbidden("Only the corporate account admin can see invoices");
        }
        List<InvoiceLine> lines = bookings.findByCorporateAccountIdOrderByCreatedAtDesc(accountId).stream()
                .filter(b -> b.getConfirmedAt() != null)
                .map(b -> new InvoiceLine(b.getBookingRef(), b.getUserId(), b.getStatus(), b.getTotalAmount(), b.getCorporateDiscount(),
                        b.getRefundedAmount(), b.getConfirmedAt())).toList();
        BigDecimal charged = lines.stream().map(InvoiceLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refunded = lines.stream().map(InvoiceLine::refunded).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Invoice(a.getId(), a.getName(), a.getGstNumber(), lines, charged, refunded, charged.subtract(refunded));
    }

    // ---------------- insurance (configuration only) ----------------

    public record InsuranceRequest(String name, String licenceNumber, Boolean active, String reason) {}

    @Transactional
    public InsurancePartner saveInsurer(Long id, InsuranceRequest r, Long actorId) {
        InsurancePartner p = id == null ? new InsurancePartner() : insurers.findById(id).orElseThrow(() -> ApiException.notFound("Insurance partner"));
        if (r.name() != null) p.setName(r.name().trim());
        if (r.licenceNumber() != null) p.setLicenceNumber(r.licenceNumber());
        if (Boolean.TRUE.equals(r.active()) && !p.isApiConfigured()) {
            throw ApiException.badRequest("INSURANCE_NOT_INTEGRATED", "A partner can be activated only after its policy API is integrated and tested");
        }
        if (r.active() != null) p.setActive(r.active());
        if (p.getName() == null || p.getName().isBlank()) throw ApiException.badRequest("VALIDATION_FAILED", "Name is required");
        insurers.save(p);
        audit.record(actorId, "INSURANCE_PARTNER_SAVED", "INSURANCE_PARTNER", p.getId(), null, p.getName() + " active=" + p.isActive(), r.reason());
        return p;
    }

    public List<InsurancePartner> insurers() { return insurers.findAll(); }

    public Map<String, Object> insuranceStatus() {
        boolean available = settings.getBool("bus.insurance.enabled", false) && insurers.findAll().stream().anyMatch(p -> p.isActive() && p.isApiConfigured());
        return Map.of("available", available, "message", available ? "Optional travel insurance is available"
                : "Travel insurance is not available yet. It will be offered only through an authorised insurance partner.");
    }
}
