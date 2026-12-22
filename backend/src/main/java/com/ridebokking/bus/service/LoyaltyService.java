package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.LoyaltyAccount;
import com.ridebokking.bus.domain.LoyaltyTransaction;
import com.ridebokking.bus.repo.BusRepositories.LoyaltyAccountRepository;
import com.ridebokking.bus.repo.BusRepositories.LoyaltyTxnRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reward points. 1 point = Rs 1. Points are earned on paid bookings, referrals, festival grants and
 * cashback offers. Each earning has its own expiry date; redemption uses the oldest points first.
 */
@Service
public class LoyaltyService {

    private final LoyaltyAccountRepository accounts;
    private final LoyaltyTxnRepository txns;
    private final SettingsService settings;

    public LoyaltyService(LoyaltyAccountRepository accounts, LoyaltyTxnRepository txns, SettingsService settings) {
        this.accounts = accounts;
        this.txns = txns;
        this.settings = settings;
    }

    public record Summary(int balance, List<LoyaltyTransaction> history) {}

    public Summary summary(Long userId) {
        return new Summary(accounts.findById(userId).map(LoyaltyAccount::getPointsBalance).orElse(0), txns.findTop50ByUserIdOrderByCreatedAtDesc(userId));
    }

    public int balance(Long userId) { return accounts.findById(userId).map(LoyaltyAccount::getPointsBalance).orElse(0); }

    private LoyaltyAccount lockAccount(Long userId) {
        return accounts.lockByUser(userId).orElseGet(() -> {
            LoyaltyAccount a = new LoyaltyAccount();
            a.setUserId(userId);
            return accounts.saveAndFlush(a);
        });
    }

    @Transactional
    public void earn(Long userId, int points, String type, String reference) {
        if (points <= 0) return;
        if (reference != null && txns.existsByUserIdAndTxnTypeAndReference(userId, type, reference)) return; // never twice
        LoyaltyAccount a = lockAccount(userId);
        LoyaltyTransaction t = new LoyaltyTransaction();
        t.setUserId(userId);
        t.setPoints(points);
        t.setRemaining(points);
        t.setTxnType(type);
        t.setReference(reference);
        t.setExpiresAt(Instant.now().plus(Duration.ofDays(settings.getInt("bus.loyalty.expiry_days", 30))));
        txns.save(t);
        a.setPointsBalance(a.getPointsBalance() + points);
        a.setUpdatedAt(Instant.now());
        accounts.save(a);
    }

    /** Points earned for a paid amount (bus.loyalty.earn_percent). */
    public int pointsFor(BigDecimal paid) {
        BigDecimal pct = settings.getDecimal("bus.loyalty.earn_percent", BigDecimal.ONE);
        return paid.multiply(pct).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
    }

    /** Most points usable on an amount (bus.loyalty.max_redeem_percent), limited by the balance. */
    public int redeemable(Long userId, BigDecimal amount) {
        BigDecimal pct = settings.getDecimal("bus.loyalty.max_redeem_percent", BigDecimal.valueOf(20));
        int cap = amount.multiply(pct).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
        return Math.max(0, Math.min(cap, balance(userId)));
    }

    /** Uses points, oldest first. Throws if the balance is too low. */
    @Transactional
    public void redeem(Long userId, int points, String reference) {
        if (points <= 0) return;
        LoyaltyAccount a = lockAccount(userId);
        if (a.getPointsBalance() < points) throw ApiException.conflict("POINTS_NOT_ENOUGH", "Not enough reward points");
        int left = points;
        for (LoyaltyTransaction e : txns.openEarnings(userId, Instant.now())) {
            int use = Math.min(left, e.getRemaining());
            e.setRemaining(e.getRemaining() - use);
            txns.save(e);
            left -= use;
            if (left == 0) break;
        }
        LoyaltyTransaction t = new LoyaltyTransaction();
        t.setUserId(userId);
        t.setPoints(-points);
        t.setTxnType("REDEEM");
        t.setReference(reference);
        txns.save(t);
        a.setPointsBalance(a.getPointsBalance() - points);
        a.setUpdatedAt(Instant.now());
        accounts.save(a);
    }

    /**
     * After a paid booking that used points: the points still left are cleared, so earning starts again from zero
     * (bus.loyalty.reset_after_use). Written as a RESET entry so a cancelled booking can give them back.
     */
    @Transactional
    public void resetAfterUse(Long userId, String reference) {
        if (!settings.getBool("bus.loyalty.reset_after_use", true)) return;
        if (txns.findFirstByUserIdAndTxnTypeAndReference(userId, "RESET", reference).isPresent()) return;
        LoyaltyAccount a = lockAccount(userId);
        int left = a.getPointsBalance();
        if (left <= 0) return;
        for (LoyaltyTransaction e : txns.openEarnings(userId, Instant.EPOCH)) {
            e.setRemaining(0);
            txns.save(e);
        }
        LoyaltyTransaction t = new LoyaltyTransaction();
        t.setUserId(userId);
        t.setPoints(-left);
        t.setTxnType("RESET");
        t.setReference(reference);
        txns.save(t);
        a.setPointsBalance(0);
        a.setUpdatedAt(Instant.now());
        accounts.save(a);
    }

    /** What the customer is told before paying when left-over points will be cleared, or null. Words: bus.loyalty.reset_note. */
    public String resetNote(int left) {
        if (left <= 0 || !settings.getBool("bus.loyalty.reset_after_use", true)) return null;
        String note = settings.getString("bus.loyalty.reset_note", "-").trim();
        return note.isEmpty() || "-".equals(note) ? null : note.replace("{left}", String.valueOf(left));
    }

    /** Points cleared by {@link #resetAfterUse} for this reference (0 when nothing was cleared). */
    public int clearedBy(Long userId, String reference) {
        return txns.findFirstByUserIdAndTxnTypeAndReference(userId, "RESET", reference).map(t -> -t.getPoints()).orElse(0);
    }

    /** Takes back points (e.g. earned on a booking that was cancelled), never below zero. */
    @Transactional
    public void takeBack(Long userId, int points, String reference) {
        if (points <= 0) return;
        LoyaltyAccount a = lockAccount(userId);
        int p = Math.min(points, a.getPointsBalance());
        if (p <= 0) return;
        int left = p;
        for (LoyaltyTransaction e : txns.openEarnings(userId, Instant.now())) {
            int use = Math.min(left, e.getRemaining());
            e.setRemaining(e.getRemaining() - use);
            txns.save(e);
            left -= use;
            if (left == 0) break;
        }
        LoyaltyTransaction t = new LoyaltyTransaction();
        t.setUserId(userId);
        t.setPoints(-p);
        t.setTxnType("REVERSAL");
        t.setReference(reference);
        txns.save(t);
        a.setPointsBalance(a.getPointsBalance() - p);
        accounts.save(a);
    }

    /** Scheduler: points past their expiry date are removed. */
    @Transactional
    public int expirePoints() {
        int n = 0;
        for (LoyaltyTransaction e : txns.expired(Instant.now())) {
            int pts = e.getRemaining();
            e.setRemaining(0);
            txns.save(e);
            LoyaltyAccount a = lockAccount(e.getUserId());
            int p = Math.min(pts, a.getPointsBalance());
            a.setPointsBalance(a.getPointsBalance() - p);
            accounts.save(a);
            LoyaltyTransaction t = new LoyaltyTransaction();
            t.setUserId(e.getUserId());
            t.setPoints(-p);
            t.setTxnType("EXPIRE");
            t.setReference("earn#" + e.getId());
            txns.save(t);
            n++;
        }
        return n;
    }
}
