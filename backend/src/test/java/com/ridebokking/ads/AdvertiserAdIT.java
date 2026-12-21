package com.ridebokking.ads;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** "Promote my business": plans, UPI payment by the advertiser, Admin money check, approve -> home banner, reject -> refund. */
class AdvertiserAdIT extends IntegrationTestBase {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};

    @Autowired SettingsService settings;
    @Autowired HomeBannerRepository banners;

    private void setting(String sa, String key, String value) throws Exception {
        putJson("/api/admin/settings/" + key, sa, Map.of("value", value, "reason", "IT")).andExpect(status().isOk());
    }

    @AfterEach
    void resetSettings() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        setting(sa, "ads.upi_id", "-");
        setting(sa, "ads.gst_enabled", "false");
        setting(sa, "ads.example_title", "Sri Sai Sweets, Kakinada");
        setting(sa, "ads.example_image", "-");
    }

    @Test
    void exampleAdWordsAndPhotoComeFromAdminSettings() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        get("/api/public/ad-plans", null).andExpect(jsonPath("$.example.title").value("Sri Sai Sweets, Kakinada"))
                .andExpect(jsonPath("$.example.line").value("Kaja & pootharekulu, 10% off on 1 kg"))
                .andExpect(jsonPath("$.example.tap").value("WhatsApp"))
                .andExpect(jsonPath("$.example.imageUrl").doesNotExist());
        setting(sa, "ads.example_title", "Ravi Mobiles, Guntur");
        setting(sa, "ads.example_image", "https://cdn.example.com/shop.jpg");
        putJson("/api/admin/settings/ads.example_image", sa, Map.of("value", "javascript:x", "reason", "IT")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/ads.example_title", sa, Map.of("value", "x".repeat(61), "reason", "IT")).andExpect(status().isBadRequest());
        get("/api/public/ad-plans", null).andExpect(jsonPath("$.example.title").value("Ravi Mobiles, Guntur"))
                .andExpect(jsonPath("$.example.imageUrl").value("https://cdn.example.com/shop.jpg"));
    }

    private ResultActions upload(String url, String token, byte[] data) throws Exception {
        var b = multipart(url).file(new MockMultipartFile("file", "x.png", "image/png", data));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b);
    }

    private Map<String, Object> ad(long planId, String image) {
        Map<String, Object> m = new HashMap<>();
        m.put("businessName", "IT Sri Sai Sweets");
        m.put("contactPhone", "98765 43210");
        m.put("title", "IT Sri Sai Sweets, Kakinada");
        m.put("subtitle", "Kaja 10% off");
        m.put("imageUrl", image);
        m.put("linkType", "WHATSAPP");
        m.put("linkValue", "9876543210");
        m.put("planId", planId);
        m.put("startDate", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        return m;
    }

    @Test
    void advertiserPaysByUpiAdminConfirmsAndApprovesThenBannerIsLive() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String cust = login(TestAccounts.CUSTOMER_3);

        // Seeded plans; GST off by default; not payable until the UPI ID is set
        get("/api/public/ad-plans", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.gstEnabled").value(false))
                .andExpect(jsonPath("$.payReady").value(false))
                .andExpect(jsonPath("$.plans[*].name", Matchers.hasItems("Weekly", "Monthly")));
        java.util.List<Object> ids = read(get("/api/public/ad-plans", null), "$.plans[?(@.name=='Weekly')].id");
        long weekly = ((Number) ids.get(0)).longValue();

        // Photo upload: PNG ok and served publicly; other files refused
        String url = read(upload("/api/ads/images", cust, PNG).andExpect(status().isOk()), "$.url");
        assertThat(url).matches("/api/public/ad-images/[a-f0-9]{32}\\.png");
        get(url, null).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        upload("/api/ads/images", cust, "hello".getBytes()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        upload("/api/ads/images", null, PNG).andExpect(status().isUnauthorized());

        postJson("/api/ads", cust, ad(weekly, url)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADS_PAYMENT_NOT_READY"));
        setting(sa, "ads.upi_id", "owner@ybl");
        setting(sa, "ads.gst_enabled", "true");
        putJson("/api/admin/settings/ads.upi_id", sa, Map.of("value", "not a upi", "reason", "IT")).andExpect(status().isBadRequest());

        // Validation
        Map<String, Object> bad = ad(weekly, "javascript:x");
        postJson("/api/ads", cust, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        bad = ad(weekly, url);
        bad.put("linkValue", "123");
        postJson("/api/ads", cust, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_LINK"));
        bad = ad(weekly, url);
        bad.put("startDate", LocalDate.now().minusDays(3).toString());
        postJson("/api/ads", cust, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATES"));

        // Create: Weekly 499 + 18% GST = 589
        long id = readLong(postJson("/api/ads", cust, ad(weekly, url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.total").value(589.0))
                .andExpect(jsonPath("$.gstAmount").value(90.0)), "$.id");
        get("/api/ads/" + id + "/payment", cust).andExpect(status().isOk())
                .andExpect(jsonPath("$.upiId").value("owner@ybl"))
                .andExpect(jsonPath("$.upiLink", Matchers.startsWith("upi://pay?pa=owner%40ybl&pn=RideBooking&am=589.00&cu=INR&tn=RideBooking%20AD-")));
        get("/api/ads/" + id + "/payment-qr.png", cust).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        // Someone else cannot see it
        get("/api/ads/" + id + "/payment", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isNotFound());

        // Approve before money is confirmed: refused
        postJson("/api/admin/ad-requests/" + id + "/approve", sa, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_CONFIRMED"));

        // "I have paid" with UTR + screenshot
        postJson("/api/ads/" + id + "/paid", cust, Map.of("utr", "12 34 5678 9012", "paidFrom", "PhonePe")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENT_CHECK")).andExpect(jsonPath("$.paymentUtr").value("123456789012"));
        upload("/api/ads/" + id + "/payment-proof", cust, PNG).andExpect(status().isOk()).andExpect(jsonPath("$.hasProof").value(true));

        // Admin: in "check payment", screenshot opens, only Super Admin
        get("/api/admin/ad-requests?filter=CHECK_PAYMENT", sa).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", Matchers.hasItem((int) id)));
        get("/api/admin/ad-requests/" + id + "/payment-proof", sa).andExpect(status().isOk());
        get("/api/admin/ad-requests", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());
        get("/api/admin/ad-requests", cust).andExpect(status().isForbidden());

        // Money not found -> advertiser sends again -> confirmed -> approved
        postJson("/api/admin/ad-requests/" + id + "/reject-payment", sa, Map.of("reason", "UTR not found")).andExpect(status().isOk());
        get("/api/ads/mine", cust).andExpect(jsonPath("$[?(@.id==" + id + ")].status", Matchers.contains("PAYMENT_NOT_FOUND")));
        postJson("/api/ads/" + id + "/paid", cust, Map.of("utr", "123456789013")).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/confirm-payment", sa, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_APPROVAL"));
        postJson("/api/ads/" + id + "/paid", cust, Map.of()).andExpect(status().isConflict());
        postJson("/api/admin/ad-requests/" + id + "/approve", sa, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LIVE"));

        // The banner is live on the home screens with WhatsApp link and button word; views/taps go to the advertiser
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Sri Sai Sweets, Kakinada')].linkUrl", Matchers.contains("https://wa.me/919876543210")))
                .andExpect(jsonPath("$[?(@.title=='IT Sri Sai Sweets, Kakinada')].buttonLabel", Matchers.contains("Chat on WhatsApp")))
                .andExpect(jsonPath("$[?(@.title=='IT Sri Sai Sweets, Kakinada')].subtitle", Matchers.contains("Kaja 10% off")));
        java.util.List<Object> bid = read(get("/api/admin/ad-requests?filter=LIVE", sa), "$.items[?(@.id==" + id + ")].bannerId");
        long bannerId = ((Number) bid.get(0)).longValue();
        postJson("/api/public/banners/" + bannerId + "/click", null, null).andExpect(status().isNoContent());
        get("/api/ads/mine", cust).andExpect(jsonPath("$[?(@.id==" + id + ")].taps", Matchers.contains(1)))
                .andExpect(jsonPath("$[?(@.id==" + id + ")].views", Matchers.contains(Matchers.greaterThanOrEqualTo(1))));
        assertThat(banners.findById(bannerId).orElseThrow().getAdvertiserAdId()).isEqualTo(id);
    }

    @Test
    void rejectedAdAfterPaymentNeedsRefundAndAdminSetsPlanPrices() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String cust = login(TestAccounts.CUSTOMER_FEMALE);
        setting(sa, "ads.upi_id", "owner@ybl");

        long plan = readLong(postJson("/api/admin/ad-plans", sa, Map.of("name", "IT Festival", "days", 3, "price", 299, "active", true, "reason", "IT"))
                .andExpect(status().isOk()), "$.id");
        putJson("/api/admin/ad-plans/" + plan, sa, Map.of("price", 249, "reason", "IT")).andExpect(status().isOk()).andExpect(jsonPath("$.price").value(249.0));
        postJson("/api/admin/ad-plans", sa, Map.of("name", "IT Bad", "days", 0, "price", 1, "reason", "IT")).andExpect(status().isBadRequest());
        postJson("/api/admin/ad-plans", cust, Map.of("name", "x", "days", 1, "price", 1)).andExpect(status().isForbidden());

        long id = readLong(postJson("/api/ads", cust, ad(plan, "https://cdn.example.com/a.jpg")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(249.0)).andExpect(jsonPath("$.gstAmount").value(0.0))
                .andExpect(jsonPath("$.endDate").value(LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString())), "$.id");
        postJson("/api/ads/" + id + "/paid", cust, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/confirm-payment", sa, Map.of("reason", "seen in PhonePe")).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/reject", sa, Map.of("reason", "Photo not clear")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.paymentStatus").value("REFUND_DUE"));
        get("/api/admin/ad-requests?filter=REFUNDS", sa).andExpect(jsonPath("$.items[*].id", Matchers.hasItem((int) id)));
        postJson("/api/admin/ad-requests/" + id + "/approve", sa, null).andExpect(status().isConflict());
        postJson("/api/admin/ad-requests/" + id + "/refunded", sa, Map.of("reason", "sent back by UPI")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));
        get("/api/ads/mine", cust).andExpect(jsonPath("$[?(@.id==" + id + ")].rejectReason", Matchers.contains("Photo not clear")));
        putJson("/api/admin/ad-plans/" + plan, sa, Map.of("active", false, "reason", "IT")).andExpect(status().isOk());
        get("/api/public/ad-plans", null).andExpect(jsonPath("$.plans[*].name", Matchers.not(Matchers.hasItem("IT Festival"))));
    }

    @Test
    void advertiserEditsFirstEditGoesLiveLaterEditsNeedApprovalAndPaidDatesCityStayFixed() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String cust = login(TestAccounts.CUSTOMER_MALE);
        setting(sa, "ads.upi_id", "owner@ybl");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        long plan = readLong(postJson("/api/admin/ad-plans", sa, Map.of("name", "IT Edit plan", "days", 7, "price", 100, "active", true, "reason", "IT"))
                .andExpect(status().isOk()), "$.id");

        Map<String, Object> body = ad(plan, "https://cdn.example.com/e1.jpg");
        body.put("title", "IT Edit A");
        body.put("startDate", today.plusDays(2).toString());
        long id = readLong(postJson("/api/ads", cust, body).andExpect(status().isOk()), "$.id");

        // Before approval: free edit; moving the start date moves the end date (7 days stay 7 days)
        Map<String, Object> e = new HashMap<>(body);
        e.put("startDate", today.plusDays(3).toString());
        e.put("endDate", today.plusDays(40).toString()); // ignored: end date always follows the plan
        putJson("/api/ads/" + id, cust, e).andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value(today.plusDays(3).toString()))
                .andExpect(jsonPath("$.endDate").value(today.plusDays(9).toString()))
                .andExpect(jsonPath("$.nextEditNeedsApproval").value(false));
        putJson("/api/ads/" + id, login(TestAccounts.CUSTOMER_3), e).andExpect(status().isNotFound());

        // After "I have paid": dates and city are fixed, words can still change
        postJson("/api/ads/" + id + "/paid", cust, null).andExpect(status().isOk()).andExpect(jsonPath("$.canChangeDate").value(false));
        Map<String, Object> moved = new HashMap<>(e);
        moved.put("startDate", today.plusDays(5).toString());
        putJson("/api/ads/" + id, cust, moved).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AD_PAID_DATES_FIXED"));
        Map<String, Object> city = new HashMap<>(e);
        city.put("cityId", 1);
        putJson("/api/ads/" + id, cust, city).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AD_PAID_CITY_FIXED"));
        postJson("/api/admin/ad-requests/" + id + "/confirm-payment", sa, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/approve", sa, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SCHEDULED"));
        get("/api/ads/" + id, cust).andExpect(jsonPath("$.nextEditNeedsApproval").value(false));
        long bannerId = ((Number) ((java.util.List<Object>) read(get("/api/admin/ad-requests?filter=LIVE", sa), "$.items[?(@.id==" + id + ")].bannerId")).get(0)).longValue();

        // 1st edit after approval: live at once, banner changes, paid dates stay
        e.put("title", "IT Edit B");
        e.put("linkType", "CALL");
        putJson("/api/ads/" + id, cust, e).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("IT Edit B"))
                .andExpect(jsonPath("$.endDate").value(today.plusDays(9).toString()))
                .andExpect(jsonPath("$.editCount").value(1))
                .andExpect(jsonPath("$.nextEditNeedsApproval").value(true))
                .andExpect(jsonPath("$.pendingEdit").doesNotExist());
        HomeBanner b = banners.findById(bannerId).orElseThrow();
        assertThat(b.getTitle()).isEqualTo("IT Edit B");
        assertThat(b.getLinkUrl()).isEqualTo("tel:+919876543210");
        assertThat(b.getValidFrom()).isEqualTo(today.plusDays(3).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant());
        assertThat(b.getValidTo()).isEqualTo(today.plusDays(10).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant());

        // Same again: nothing changed
        putJson("/api/ads/" + id, cust, e).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NO_CHANGES"));

        // 2nd edit: waits for Admin, old ad keeps showing
        e.put("title", "IT Edit C");
        putJson("/api/ads/" + id, cust, e).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("IT Edit B"))
                .andExpect(jsonPath("$.editStatus").value("PENDING"))
                .andExpect(jsonPath("$.pendingEdit.title").value("IT Edit C"));
        assertThat(banners.findById(bannerId).orElseThrow().getTitle()).isEqualTo("IT Edit B");
        get("/api/admin/ad-requests?filter=EDITS", sa).andExpect(jsonPath("$.items[*].id", Matchers.hasItem((int) id)))
                .andExpect(jsonPath("$.counts.edits", Matchers.greaterThanOrEqualTo(1)));
        postJson("/api/admin/ad-requests/" + id + "/reject-edit", sa, Map.of("reason", "Wrong phone")).andExpect(status().isOk())
                .andExpect(jsonPath("$.editStatus").value("REJECTED")).andExpect(jsonPath("$.title").value("IT Edit B"));
        get("/api/ads/" + id, cust).andExpect(jsonPath("$.editRejectReason").value("Wrong phone"));

        // 3rd edit: approved by Admin -> banner changes
        e.put("title", "IT Edit D");
        putJson("/api/ads/" + id, cust, e).andExpect(status().isOk()).andExpect(jsonPath("$.editStatus").value("PENDING"));
        postJson("/api/admin/ad-requests/" + id + "/approve-edit", login(TestAccounts.CITY_ADMIN_HYD), null).andExpect(status().isForbidden());
        postJson("/api/admin/ad-requests/" + id + "/approve-edit", sa, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("IT Edit D")).andExpect(jsonPath("$.editStatus").doesNotExist());
        assertThat(banners.findById(bannerId).orElseThrow().getTitle()).isEqualTo("IT Edit D");
        postJson("/api/admin/ad-requests/" + id + "/approve-edit", sa, null).andExpect(status().isConflict());

        // A live ad: words can change, the dates cannot
        Map<String, Object> live = ad(plan, "https://cdn.example.com/e2.jpg");
        live.put("title", "IT Live ad");
        long lid = readLong(postJson("/api/ads", cust, live).andExpect(status().isOk()), "$.id");
        postJson("/api/ads/" + lid + "/paid", cust, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + lid + "/confirm-payment", sa, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + lid + "/approve", sa, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("LIVE"))
                .andExpect(jsonPath("$.canChangeDate").value(false));
        live.put("startDate", today.plusDays(1).toString());
        putJson("/api/ads/" + lid, cust, live).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AD_PAID_DATES_FIXED"));
        live.put("startDate", today.toString());
        live.put("subtitle", "New offer line");
        putJson("/api/ads/" + lid, cust, live).andExpect(status().isOk()).andExpect(jsonPath("$.subtitle").value("New offer line"));
        putJson("/api/admin/ad-plans/" + plan, sa, Map.of("active", false, "reason", "IT")).andExpect(status().isOk());
    }
}
