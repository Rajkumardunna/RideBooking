package com.ridebokking.ads;

import com.ridebokking.ads.AdRepositories.AdPlanRepository;
import com.ridebokking.ads.AdRepositories.AdvertiserAdRepository;
import com.ridebokking.bus.service.TicketQr;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * "Promote my business": businesses buy a Weekly/Monthly ad plan and pay by UPI straight to the owner's UPI ID
 * (no payment gateway, no fee). Super Admin checks the money in the UPI/bank app, confirms it, then approves the ad;
 * an approved ad becomes a home banner for its dates (app home and website home, Offers row).
 */
@Service
public class AdvertiserAdService {

    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final Set<String> LINK_TYPES = Set.of("NONE", "WHATSAPP", "CALL", "WEBSITE", "MAPS");
    static final int MAX_START_DAYS_AHEAD = 60;
    static final int MAX_OPEN_REQUESTS = 5;
    /** Advertiser ads come after the ads Admin adds by hand (those usually use order 0 to 99). */
    static final int ADVERTISER_SORT_ORDER = 100;
    private static final Pattern WEB_URL = Pattern.compile("^https?://[^\\s]{3,490}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern UTR = Pattern.compile("^[A-Za-z0-9]{6,30}$");

    private final AdvertiserAdRepository ads;
    private final AdPlanRepository plans;
    private final HomeBannerRepository banners;
    private final CityRepository cities;
    private final SettingsService settings;
    private final AdImageStorage storage;
    private final AuditService audit;

    public AdvertiserAdService(AdvertiserAdRepository ads, AdPlanRepository plans, HomeBannerRepository banners, CityRepository cities,
                               SettingsService settings, AdImageStorage storage, AuditService audit) {
        this.ads = ads;
        this.plans = plans;
        this.banners = banners;
        this.cities = cities;
        this.settings = settings;
        this.storage = storage;
        this.audit = audit;
    }

    public record CreateRequest(String businessName, String contactPhone, String title, String subtitle, String imageUrl,
                                String linkType, String linkValue, Long cityId, Long planId, LocalDate startDate) {}

    public record PaidRequest(String utr, String paidFrom) {}

    public record PlanRequest(String name, Integer days, BigDecimal price, Boolean active, Integer sortOrder, String reason) {}

    // ------------------------------------------------------------------ settings

    boolean enabled() { return settings.getBool("ads.self_serve_enabled", true); }

    String upiId() {
        String v = settings.getString("ads.upi_id", "-").trim();
        return v.isEmpty() || "-".equals(v) ? null : v;
    }

    String upiName() {
        String v = settings.getString("ads.upi_name", "-").trim();
        return v.isEmpty() || "-".equals(v) ? "RideBooking" : v;
    }

    BigDecimal gstPercent() {
        if (!settings.getBool("ads.gst_enabled", false)) return BigDecimal.ZERO;
        return settings.getDecimal("ads.gst_percent", BigDecimal.valueOf(18));
    }

    /** Plans and price rules for the "Promote my business" page (no sign-in needed). */
    @Transactional(readOnly = true)
    public Map<String, Object> publicInfo() {
        BigDecimal gst = gstPercent();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled());
        m.put("payReady", upiId() != null);
        m.put("gstEnabled", gst.signum() > 0);
        m.put("gstPercent", gst);
        m.put("plans", plans.findByActiveTrueOrderBySortOrderAscIdAsc().stream().map(p -> {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", p.getId());
            v.put("name", p.getName());
            v.put("days", p.getDays());
            v.put("price", p.getPrice());
            BigDecimal g = gstOn(p.getPrice(), gst);
            v.put("gstAmount", g);
            v.put("total", p.getPrice().add(g));
            return v;
        }).toList());
        return m;
    }

    static BigDecimal gstOn(BigDecimal price, BigDecimal percent) {
        return price.multiply(percent).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
    }

    static LocalDate today() { return LocalDate.now(INDIA); }

    // ------------------------------------------------------------------ advertiser

    @Transactional
    public Map<String, Object> create(Long userId, CreateRequest r) {
        if (!enabled()) throw ApiException.conflict("ADS_CLOSED", "Advertising is closed right now. Please try again later.");
        if (upiId() == null) throw ApiException.conflict("ADS_PAYMENT_NOT_READY", "Ad payments are not set up yet. Please try again later or contact support.");
        long open = ads.findByUserIdOrderByIdDesc(userId).stream().filter(a -> AdvertiserAd.PENDING.equals(a.getReviewStatus())).count();
        if (open >= MAX_OPEN_REQUESTS) throw ApiException.conflict("TOO_MANY_OPEN_ADS", "You already have " + open + " ads waiting. Pay or finish those first.");
        AdPlan plan = r.planId() == null ? null : plans.findById(r.planId()).filter(AdPlan::isActive).orElse(null);
        if (plan == null) throw ApiException.badRequest("INVALID_PLAN", "Please choose a plan");

        AdvertiserAd a = new AdvertiserAd();
        a.setUserId(userId);
        a.setBusinessName(required(r.businessName(), "Business name", 2, 120));
        a.setContactPhone(phone(r.contactPhone()));
        a.setTitle(required(r.title(), "Title", 2, 60));
        String sub = r.subtitle() == null ? null : r.subtitle().strip();
        if (sub != null && sub.length() > 100) throw ApiException.badRequest("VALIDATION_FAILED", "One-line text is too long (max 100 letters)");
        a.setSubtitle(sub == null || sub.isEmpty() ? null : sub);
        String img = r.imageUrl() == null ? null : r.imageUrl().strip();
        if (!BannerService.validImage(img)) throw ApiException.badRequest("INVALID_IMAGE_URL", "Upload a photo, or paste a photo link starting with https://");
        a.setImageUrl(img);
        String type = r.linkType() == null || r.linkType().isBlank() ? "NONE" : r.linkType().strip().toUpperCase();
        if (!LINK_TYPES.contains(type)) throw ApiException.badRequest("INVALID_LINK", "Choose what opens when the ad is tapped");
        a.setLinkType(type);
        a.setLinkValue("NONE".equals(type) ? null : r.linkValue() == null ? null : r.linkValue().strip());
        linkUrl(type, a.getLinkValue()); // validates
        if (r.cityId() != null && !cities.existsById(r.cityId())) throw ApiException.badRequest("INVALID_CITY", "Unknown city");
        a.setCityId(r.cityId());
        LocalDate start = r.startDate() == null ? today() : r.startDate();
        if (start.isBefore(today())) throw ApiException.badRequest("INVALID_DATES", "Start date cannot be in the past");
        if (start.isAfter(today().plusDays(MAX_START_DAYS_AHEAD))) throw ApiException.badRequest("INVALID_DATES", "Start date must be within " + MAX_START_DAYS_AHEAD + " days");
        a.setPlanId(plan.getId());
        a.setPlanName(plan.getName());
        a.setDays(plan.getDays());
        a.setStartDate(start);
        a.setEndDate(start.plusDays(plan.getDays() - 1L));
        BigDecimal gst = gstPercent();
        a.setPrice(plan.getPrice());
        a.setGstPercent(gst);
        a.setGstAmount(gstOn(plan.getPrice(), gst));
        a.setTotal(plan.getPrice().add(a.getGstAmount()));
        ads.save(a);
        audit.record(userId, "AD_REQUESTED", "ADVERTISER_AD", a.getId(), null, a.getRef() + " " + a.getPlanName() + " " + a.getTotal(), null);
        return view(a, false);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine(Long userId) {
        return ads.findByUserIdOrderByIdDesc(userId).stream().map(a -> view(a, false)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> mineOne(Long userId, Long id) { return view(own(userId, id), false); }

    /** UPI payment details: amount, UPI ID and the upi:// link that opens PhonePe/GPay/Paytm with everything filled. */
    @Transactional(readOnly = true)
    public Map<String, Object> payment(Long userId, Long id) {
        AdvertiserAd a = own(userId, id);
        String upi = upiId();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ref", a.getRef());
        m.put("total", a.getTotal());
        m.put("payReady", upi != null);
        m.put("upiId", upi);
        m.put("upiName", upiName());
        m.put("upiLink", upi == null ? null : upiLink(upi, upiName(), a.getTotal(), a.getRef()));
        m.put("paymentStatus", a.getPaymentStatus());
        return m;
    }

    @Transactional(readOnly = true)
    public byte[] paymentQr(Long userId, Long id) {
        AdvertiserAd a = own(userId, id);
        String upi = upiId();
        if (upi == null) throw ApiException.conflict("ADS_PAYMENT_NOT_READY", "Ad payments are not set up yet");
        return TicketQr.png(upiLink(upi, upiName(), a.getTotal(), a.getRef()), 360);
    }

    static String upiLink(String upiId, String name, BigDecimal amount, String note) {
        return "upi://pay?pa=" + enc(upiId) + "&pn=" + enc(name) + "&am=" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + "&cu=INR&tn=" + enc("RideBooking " + note);
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }

    /** "I have paid": the advertiser tells us the payment was sent (UTR number is optional but helps Admin find it). */
    @Transactional
    public Map<String, Object> markPaid(Long userId, Long id, PaidRequest r) {
        AdvertiserAd a = own(userId, id);
        if (AdvertiserAd.REJECTED.equals(a.getReviewStatus())) throw ApiException.conflict("AD_REJECTED", "This ad was rejected");
        if (!AdvertiserAd.UNPAID.equals(a.getPaymentStatus()) && !AdvertiserAd.PAY_REJECTED.equals(a.getPaymentStatus())
                && !AdvertiserAd.SUBMITTED.equals(a.getPaymentStatus())) {
            throw ApiException.conflict("ALREADY_PAID", "Payment for this ad is already confirmed");
        }
        String utr = r == null || r.utr() == null ? null : r.utr().replaceAll("\\s", "");
        if (utr != null && utr.isEmpty()) utr = null;
        if (utr != null && !UTR.matcher(utr).matches()) throw ApiException.badRequest("INVALID_UTR", "UTR / transaction ID has 6 to 30 letters and numbers (usually 12 numbers)");
        String app = r == null || r.paidFrom() == null ? null : r.paidFrom().strip();
        if (app != null && app.length() > 30) app = app.substring(0, 30);
        a.setPaymentUtr(utr);
        a.setPaymentApp(app == null || app.isEmpty() ? null : app);
        a.setPaymentStatus(AdvertiserAd.SUBMITTED);
        a.setPaymentSubmittedAt(Instant.now());
        a.setUpdatedAt(Instant.now());
        audit.record(userId, "AD_PAYMENT_SENT", "ADVERTISER_AD", a.getId(), null, a.getRef() + " utr=" + utr, null);
        return view(a, false);
    }

    @Transactional
    public Map<String, Object> saveProof(Long userId, Long id, MultipartFile file) {
        AdvertiserAd a = own(userId, id);
        if (AdvertiserAd.CONFIRMED.equals(a.getPaymentStatus()) || AdvertiserAd.REJECTED.equals(a.getReviewStatus())) {
            throw ApiException.conflict("ALREADY_CHECKED", "This payment is already checked");
        }
        a.setPaymentProof(storage.saveProof(file));
        a.setUpdatedAt(Instant.now());
        return view(a, false);
    }

    private AdvertiserAd own(Long userId, Long id) {
        AdvertiserAd a = ads.findById(id).orElseThrow(() -> ApiException.notFound("Ad"));
        if (!a.getUserId().equals(userId)) throw ApiException.notFound("Ad");
        return a;
    }

    // ------------------------------------------------------------------ Super Admin

    /** filter: CHECK_PAYMENT, APPROVAL, LIVE, REJECTED, REFUNDS or ALL. */
    @Transactional(readOnly = true)
    public Map<String, Object> adminList(String filter) {
        String f = filter == null ? "ALL" : filter.toUpperCase();
        List<AdvertiserAd> list = ads.findTop300ByOrderByIdDesc().stream().filter(a -> switch (f) {
            case "CHECK_PAYMENT" -> AdvertiserAd.SUBMITTED.equals(a.getPaymentStatus()) && !AdvertiserAd.REJECTED.equals(a.getReviewStatus());
            case "APPROVAL" -> AdvertiserAd.CONFIRMED.equals(a.getPaymentStatus()) && AdvertiserAd.PENDING.equals(a.getReviewStatus());
            case "LIVE" -> AdvertiserAd.APPROVED.equals(a.getReviewStatus());
            case "REJECTED" -> AdvertiserAd.REJECTED.equals(a.getReviewStatus()) || AdvertiserAd.PAY_REJECTED.equals(a.getPaymentStatus());
            case "REFUNDS" -> AdvertiserAd.REFUND_DUE.equals(a.getPaymentStatus()) || AdvertiserAd.REFUNDED.equals(a.getPaymentStatus());
            case "UNPAID" -> AdvertiserAd.UNPAID.equals(a.getPaymentStatus()) && AdvertiserAd.PENDING.equals(a.getReviewStatus());
            default -> true;
        }).toList();
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("checkPayment", ads.countByPaymentStatus(AdvertiserAd.SUBMITTED));
        counts.put("approval", ads.countByPaymentStatusAndReviewStatus(AdvertiserAd.CONFIRMED, AdvertiserAd.PENDING));
        counts.put("refundDue", ads.countByPaymentStatus(AdvertiserAd.REFUND_DUE));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("counts", counts);
        m.put("items", list.stream().map(a -> view(a, true)).toList());
        return m;
    }

    @Transactional
    public Map<String, Object> confirmPayment(Long id, Long actorId, String note) {
        AdvertiserAd a = byId(id);
        if (AdvertiserAd.REJECTED.equals(a.getReviewStatus())) throw ApiException.conflict("AD_REJECTED", "This ad was rejected");
        if (AdvertiserAd.CONFIRMED.equals(a.getPaymentStatus())) throw ApiException.conflict("ALREADY_CONFIRMED", "Money is already confirmed");
        if (AdvertiserAd.REFUND_DUE.equals(a.getPaymentStatus()) || AdvertiserAd.REFUNDED.equals(a.getPaymentStatus())) {
            throw ApiException.conflict("REFUND_STATE", "This payment is being refunded");
        }
        String before = a.getPaymentStatus();
        a.setPaymentStatus(AdvertiserAd.CONFIRMED);
        checked(a, actorId, note);
        audit.record(actorId, "AD_PAYMENT_CONFIRMED", "ADVERTISER_AD", a.getId(), before, a.getRef() + " " + a.getTotal(), note);
        return view(a, true);
    }

    @Transactional
    public Map<String, Object> rejectPayment(Long id, Long actorId, String reason) {
        AdvertiserAd a = byId(id);
        String why = required(reason, "Reason", 3, 200);
        if (!AdvertiserAd.SUBMITTED.equals(a.getPaymentStatus()) && !AdvertiserAd.UNPAID.equals(a.getPaymentStatus())) {
            throw ApiException.conflict("NOT_WAITING", "Only a payment waiting for a check can be rejected");
        }
        a.setPaymentStatus(AdvertiserAd.PAY_REJECTED);
        checked(a, actorId, why);
        audit.record(actorId, "AD_PAYMENT_REJECTED", "ADVERTISER_AD", a.getId(), AdvertiserAd.SUBMITTED, a.getRef(), why);
        return view(a, true);
    }

    /** Approve: needs confirmed money. Makes the home banner (start date 00:00 to the day after the end date, India time). */
    @Transactional
    public Map<String, Object> approve(Long id, Long actorId) {
        AdvertiserAd a = byId(id);
        if (!AdvertiserAd.PENDING.equals(a.getReviewStatus())) throw ApiException.conflict("ALREADY_REVIEWED", "This ad is already " + a.getReviewStatus().toLowerCase());
        if (!AdvertiserAd.CONFIRMED.equals(a.getPaymentStatus())) throw ApiException.conflict("PAYMENT_NOT_CONFIRMED", "Confirm the money first (Ad requests > Check payment)");
        if (a.getEndDate().isBefore(today())) throw ApiException.conflict("AD_DATES_PASSED", "The dates of this ad have passed. Reject it so the money is refunded.");
        HomeBanner b = new HomeBanner();
        b.setTitle(a.getTitle());
        b.setSubtitle(a.getSubtitle());
        b.setButtonLabel(buttonLabel(a.getLinkType()));
        b.setImageUrl(a.getImageUrl());
        b.setLinkUrl(linkUrl(a.getLinkType(), a.getLinkValue()));
        b.setAdvertiser(a.getBusinessName() + " · " + a.getContactPhone());
        b.setCityId(a.getCityId());
        b.setService("ALL");
        b.setSortOrder(ADVERTISER_SORT_ORDER);
        b.setValidFrom(a.getStartDate().atStartOfDay(INDIA).toInstant());
        b.setValidTo(a.getEndDate().plusDays(1).atStartOfDay(INDIA).toInstant());
        b.setActive(true);
        b.setCreatedBy(actorId);
        b.setAdvertiserAdId(a.getId());
        banners.save(b);
        a.setBannerId(b.getId());
        a.setReviewStatus(AdvertiserAd.APPROVED);
        a.setReviewedBy(actorId);
        a.setReviewedAt(Instant.now());
        a.setUpdatedAt(Instant.now());
        audit.record(actorId, "AD_APPROVED", "ADVERTISER_AD", a.getId(), null, a.getRef() + " banner=" + b.getId(), null);
        return view(a, true);
    }

    /** Reject the ad (reason is shown to the advertiser). Money already sent becomes REFUND_DUE. */
    @Transactional
    public Map<String, Object> reject(Long id, Long actorId, String reason) {
        AdvertiserAd a = byId(id);
        String why = required(reason, "Reason", 3, 200);
        if (!AdvertiserAd.PENDING.equals(a.getReviewStatus())) throw ApiException.conflict("ALREADY_REVIEWED", "This ad is already " + a.getReviewStatus().toLowerCase());
        a.setReviewStatus(AdvertiserAd.REJECTED);
        a.setRejectReason(why);
        a.setReviewedBy(actorId);
        a.setReviewedAt(Instant.now());
        if (AdvertiserAd.CONFIRMED.equals(a.getPaymentStatus()) || AdvertiserAd.SUBMITTED.equals(a.getPaymentStatus())) a.setPaymentStatus(AdvertiserAd.REFUND_DUE);
        a.setUpdatedAt(Instant.now());
        audit.record(actorId, "AD_REJECTED", "ADVERTISER_AD", a.getId(), null, a.getRef() + " payment=" + a.getPaymentStatus(), why);
        return view(a, true);
    }

    @Transactional
    public Map<String, Object> markRefunded(Long id, Long actorId, String note) {
        AdvertiserAd a = byId(id);
        if (!AdvertiserAd.REFUND_DUE.equals(a.getPaymentStatus())) throw ApiException.conflict("NO_REFUND_DUE", "No refund is due for this ad");
        a.setPaymentStatus(AdvertiserAd.REFUNDED);
        checked(a, actorId, note == null || note.isBlank() ? a.getPaymentNote() : note.strip());
        audit.record(actorId, "AD_REFUNDED", "ADVERTISER_AD", a.getId(), AdvertiserAd.REFUND_DUE, a.getRef() + " " + a.getTotal(), note);
        return view(a, true);
    }

    @Transactional(readOnly = true)
    public byte[] proof(Long id) {
        AdvertiserAd a = byId(id);
        if (a.getPaymentProof() == null) throw ApiException.notFound("Screenshot");
        return storage.proof(a.getPaymentProof());
    }

    @Transactional(readOnly = true)
    public String proofName(Long id) { return byId(id).getPaymentProof(); }

    private void checked(AdvertiserAd a, Long actorId, String note) {
        a.setPaymentCheckedBy(actorId);
        a.setPaymentCheckedAt(Instant.now());
        if (note != null && !note.isBlank()) a.setPaymentNote(note.strip().length() > 200 ? note.strip().substring(0, 200) : note.strip());
        a.setUpdatedAt(Instant.now());
    }

    private AdvertiserAd byId(Long id) { return ads.findById(id).orElseThrow(() -> ApiException.notFound("Ad")); }

    // ------------------------------------------------------------------ plans (Super Admin)

    public List<AdPlan> allPlans() { return plans.findAllByOrderBySortOrderAscIdAsc(); }

    @Transactional
    public AdPlan savePlan(Long id, PlanRequest r, Long actorId) {
        AdPlan p = id == null ? new AdPlan() : plans.findById(id).orElseThrow(() -> ApiException.notFound("Plan"));
        String before = id == null ? null : p.getName() + " " + p.getDays() + "d " + p.getPrice() + " active=" + p.isActive();
        if (r.name() != null) p.setName(required(r.name(), "Plan name", 2, 40));
        if (r.days() != null) p.setDays(r.days());
        if (r.price() != null) p.setPrice(r.price().setScale(2, RoundingMode.HALF_UP));
        if (r.active() != null) p.setActive(r.active());
        if (r.sortOrder() != null) p.setSortOrder(r.sortOrder());
        if (p.getName() == null) throw ApiException.badRequest("VALIDATION_FAILED", "Plan name is required");
        if (p.getDays() < 1 || p.getDays() > 366) throw ApiException.badRequest("VALIDATION_FAILED", "Days must be 1 to 366");
        if (p.getPrice() == null || p.getPrice().signum() < 0 || p.getPrice().compareTo(BigDecimal.valueOf(1_000_000)) > 0) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Price must be 0 to 10,00,000");
        }
        if (id != null) p.setUpdatedAt(Instant.now());
        plans.save(p);
        audit.record(actorId, id == null ? "AD_PLAN_CREATED" : "AD_PLAN_UPDATED", "AD_PLAN", p.getId(), before,
                p.getName() + " " + p.getDays() + "d " + p.getPrice() + " active=" + p.isActive(), r.reason());
        return p;
    }

    // ------------------------------------------------------------------ helpers

    /** The banner link for a tap choice. WhatsApp/Call take a phone number; Website/Maps take a https:// link. */
    static String linkUrl(String type, String value) {
        switch (type) {
            case "NONE":
                return null;
            case "WHATSAPP": {
                String d = indianDigits(value, "WhatsApp number");
                return "https://wa.me/" + d;
            }
            case "CALL": {
                String d = indianDigits(value, "Phone number");
                return "tel:+" + d;
            }
            default: {
                if (value == null || !WEB_URL.matcher(value).matches()) {
                    throw ApiException.badRequest("INVALID_LINK", ("MAPS".equals(type) ? "Google Maps" : "Website") + " link must start with https://");
                }
                return value;
            }
        }
    }

    static String buttonLabel(String type) {
        return switch (type == null ? "NONE" : type) {
            case "WHATSAPP" -> "Chat on WhatsApp";
            case "CALL" -> "Call now";
            case "WEBSITE" -> "Visit";
            case "MAPS" -> "Get directions";
            default -> null;
        };
    }

    /** 10-digit Indian mobile gets 91 in front; numbers already with a country code (11 to 13 digits) stay. */
    private static String indianDigits(String value, String what) {
        String d = value == null ? "" : value.replaceAll("[^0-9]", "");
        if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
        if (d.length() == 10) d = "91" + d;
        if (d.length() < 11 || d.length() > 13) throw ApiException.badRequest("INVALID_LINK", what + " looks wrong (10-digit mobile number)");
        return d;
    }

    private static String phone(String value) {
        String d = value == null ? "" : value.replaceAll("[^0-9+]", "");
        if (!d.matches("\\+?[0-9]{10,13}")) throw ApiException.badRequest("INVALID_PHONE", "Contact phone looks wrong (10-digit mobile number)");
        return d;
    }

    private static String required(String v, String what, int min, int max) {
        String s = v == null ? "" : v.strip();
        if (s.length() < min) throw ApiException.badRequest("VALIDATION_FAILED", what + " is required");
        if (s.length() > max) throw ApiException.badRequest("VALIDATION_FAILED", what + " is too long (max " + max + ")");
        return s;
    }

    /** What the advertiser (or Admin) sees, with the simple status and taps/views of the banner. */
    Map<String, Object> view(AdvertiserAd a, boolean admin) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", a.getId());
        v.put("ref", a.getRef());
        v.put("status", status(a, Instant.now()));
        v.put("businessName", a.getBusinessName());
        v.put("contactPhone", a.getContactPhone());
        v.put("title", a.getTitle());
        v.put("subtitle", a.getSubtitle());
        v.put("imageUrl", a.getImageUrl());
        v.put("linkType", a.getLinkType());
        v.put("linkValue", a.getLinkValue());
        v.put("cityId", a.getCityId());
        v.put("cityName", a.getCityId() == null ? null : cities.findById(a.getCityId()).map(c -> c.getName()).orElse(null));
        v.put("planId", a.getPlanId());
        v.put("planName", a.getPlanName());
        v.put("days", a.getDays());
        v.put("startDate", a.getStartDate());
        v.put("endDate", a.getEndDate());
        v.put("price", a.getPrice());
        v.put("gstPercent", a.getGstPercent());
        v.put("gstAmount", a.getGstAmount());
        v.put("total", a.getTotal());
        v.put("paymentStatus", a.getPaymentStatus());
        v.put("paymentUtr", a.getPaymentUtr());
        v.put("paymentApp", a.getPaymentApp());
        v.put("hasProof", a.getPaymentProof() != null);
        v.put("paymentSubmittedAt", a.getPaymentSubmittedAt());
        v.put("paymentNote", a.getPaymentNote());
        v.put("reviewStatus", a.getReviewStatus());
        v.put("rejectReason", a.getRejectReason());
        v.put("createdAt", a.getCreatedAt());
        HomeBanner b = a.getBannerId() == null ? null : banners.findById(a.getBannerId()).orElse(null);
        v.put("views", b == null ? 0 : b.getViewCount());
        v.put("taps", b == null ? 0 : b.getClickCount());
        if (admin) {
            v.put("userId", a.getUserId());
            v.put("bannerId", a.getBannerId());
            v.put("paymentCheckedAt", a.getPaymentCheckedAt());
            v.put("reviewedAt", a.getReviewedAt());
        }
        return v;
    }

    /**
     * One simple status: AWAITING_PAYMENT, PAYMENT_CHECK, PAYMENT_NOT_FOUND, WAITING_APPROVAL, SCHEDULED, LIVE, ENDED,
     * STOPPED (banner switched off by Admin) or REJECTED.
     */
    String status(AdvertiserAd a, Instant now) {
        if (AdvertiserAd.REJECTED.equals(a.getReviewStatus())) return "REJECTED";
        if (AdvertiserAd.APPROVED.equals(a.getReviewStatus())) {
            HomeBanner b = a.getBannerId() == null ? null : banners.findById(a.getBannerId()).orElse(null);
            if (b == null || !b.isActive()) return "STOPPED";
            if (now.isBefore(b.getValidFrom())) return "SCHEDULED";
            if (!now.isBefore(b.getValidTo())) return "ENDED";
            return "LIVE";
        }
        return switch (a.getPaymentStatus()) {
            case AdvertiserAd.SUBMITTED -> "PAYMENT_CHECK";
            case AdvertiserAd.PAY_REJECTED -> "PAYMENT_NOT_FOUND";
            case AdvertiserAd.CONFIRMED -> "WAITING_APPROVAL";
            default -> "AWAITING_PAYMENT";
        };
    }
}
