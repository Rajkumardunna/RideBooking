package com.ridebokking.localride;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.ride.RideITBase;
import com.ridebokking.translate.TranslationProvider;
import com.ridebokking.translate.TranslationProviders;
import com.ridebokking.user.User;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** LocalRide chat shows the other person's messages in the reader's app language. */
class ChatTranslateIT extends RideITBase {

    @Autowired TranslationProviders providers;
    @Autowired SettingsService settings;
    @Autowired com.ridebokking.translate.ChatTranslator translator;

    @AfterEach
    void noService() {
        providers.replaceForTests(null);
        translator.resetBackoff();
        settings.update("chat.auto_translate", "true", null, "test reset");
    }

    private long book(String token, String type, double pLat, double pLng, double dLat, double dLng) throws Exception {
        return readLong(postJson("/api/localride/rides", token, Map.of("vehicleType", type, "pickupLat", pLat, "pickupLng", pLng,
                "dropLat", dLat, "dropLng", dLng, "pickupAddress", "Test pickup", "dropAddress", "Test drop", "paymentMethod", "CASH"))
                .andExpect(status().isOk()), "$.ride.id");
    }

    private void language(Long userId, String lang) {
        User u = users.findById(userId).orElseThrow();
        u.setPreferredLanguage(lang);
        users.save(u);
    }

    @Test
    void quickRepliesAndTypedMessagesAreShownInTheReadersLanguage() throws Exception {
        // Zone: south-south-west (17.25, 78.40)
        double lat = 17.25, lng = 78.40;
        var driver = eligible("BIKE", lat + 0.001, lng);
        var customer = newUser("IT Customer translate");
        language(driver.id(), "te");
        language(customer.id(), "en");
        String cTok = login(customer.phone());
        String dTok = login(driver.phone());
        long rideId = book(cTok, "BIKE", lat, lng, lat + 0.02, lng + 0.02);
        long offerId = readLong(get("/api/driver/localride/offer", dTok).andExpect(status().isOk()), "$.offerId");
        postJson("/api/driver/localride/offers/" + offerId + "/accept", dTok, null).andExpect(status().isOk());

        String drv = "/api/driver/localride/rides/" + rideId + "/messages";
        String cus = "/api/localride/rides/" + rideId + "/messages";

        // No translation service: quick replies still come in the reader's language, typed text stays as typed
        postJson(cus, cTok, Map.of("text", "I am at the pickup point")).andExpect(status().isOk());
        postJson(cus, cTok, Map.of("text", "Near the blue gate")).andExpect(status().isOk());
        postJson(drv, dTok, Map.of("text", "నేను వస్తున్నాను")).andExpect(status().isOk());
        get(drv, dTok).andExpect(jsonPath("$.language").value("te"))
                .andExpect(jsonPath("$.items[0].text").value("నేను పికప్ పాయింట్ దగ్గర ఉన్నాను"))
                .andExpect(jsonPath("$.items[0].original").value("I am at the pickup point"))
                .andExpect(jsonPath("$.items[0].translated").value(true))
                .andExpect(jsonPath("$.items[1].text").value("Near the blue gate"))
                .andExpect(jsonPath("$.items[1].translated").value(false))
                // own message is never translated
                .andExpect(jsonPath("$.items[2].text").value("నేను వస్తున్నాను"))
                .andExpect(jsonPath("$.items[2].mine").value(true));
        // The driver's Telugu quick reply reaches the English customer as the driver's English quick reply
        get(cus, cTok).andExpect(jsonPath("$.items[2].text").value("I am on the way"));

        // With a service: typed text is translated once and cached
        AtomicInteger calls = new AtomicInteger();
        providers.replaceForTests(new TranslationProvider() {
            @Override public String name() { return "FAKE"; }
            @Override public List<String> translate(List<String> texts, String target) {
                calls.incrementAndGet();
                return texts.stream().map(t -> "[" + target + "] " + t).toList();
            }
        });
        get(drv, dTok).andExpect(jsonPath("$.items[1].text").value("[te] Near the blue gate"))
                .andExpect(jsonPath("$.items[1].original").value("Near the blue gate"));
        get(drv, dTok).andExpect(jsonPath("$.items[1].text").value("[te] Near the blue gate"));
        org.junit.jupiter.api.Assertions.assertEquals(1, calls.get());
        // A Telugu reader is not charged for a message already in Telugu script
        postJson(cus, cTok, Map.of("text", "సరే")).andExpect(status().isOk());
        get(drv, dTok).andExpect(jsonPath("$.items[3].text").value("సరే"));
        org.junit.jupiter.api.Assertions.assertEquals(1, calls.get());

        // Setting off: everything as typed
        settings.update("chat.auto_translate", "false", null, "test");
        get(drv, dTok).andExpect(jsonPath("$.autoTranslate").value(false))
                .andExpect(jsonPath("$.items[0].text").value("I am at the pickup point"))
                .andExpect(jsonPath("$.items[1].text").value("Near the blue gate"));
    }

    @Test
    void serviceFailureShowsTheOriginalText() throws Exception {
        // Zone: south-south-east (17.25, 78.55)
        double lat = 17.25, lng = 78.55;
        var driver = eligible("AUTO", lat + 0.001, lng);
        var customer = newUser("IT Customer translate fail");
        language(driver.id(), "hi");
        String cTok = login(customer.phone());
        String dTok = login(driver.phone());
        long rideId = book(cTok, "AUTO", lat, lng, lat + 0.02, lng + 0.02);
        long offerId = readLong(get("/api/driver/localride/offer", dTok).andExpect(status().isOk()), "$.offerId");
        postJson("/api/driver/localride/offers/" + offerId + "/accept", dTok, null).andExpect(status().isOk());
        providers.replaceForTests(new TranslationProvider() {
            @Override public String name() { return "BROKEN"; }
            @Override public List<String> translate(List<String> texts, String target) { throw new IllegalStateException("HTTP 403"); }
        });
        postJson("/api/localride/rides/" + rideId + "/messages", cTok, Map.of("text", "Please come fast")).andExpect(status().isOk());
        get("/api/driver/localride/rides/" + rideId + "/messages", dTok).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].text").value("Please come fast"))
                .andExpect(jsonPath("$.items[0].translated").value(false));
    }
}
