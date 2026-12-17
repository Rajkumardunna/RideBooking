package com.ridebokking.translate;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Google Cloud Translation (v2, API key) and Azure AI Translator (v3, key + region), plain HTTPS, no SDK. */
final class HttpTranslationProviders {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private HttpTranslationProviders() {}

    static String post(String url, Map<String, String> headers, String body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json; charset=UTF-8").POST(HttpRequest.BodyPublishers.ofString(body));
            headers.forEach(b::header);
            HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("Translation service answered HTTP " + r.statusCode());
            return r.body();
        } catch (IOException e) {
            throw new IllegalStateException("Translation service not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    /** https://cloud.google.com/translate/docs/reference/rest/v2/translate */
    static final class Google implements TranslationProvider {
        private final String apiKey;
        private final String baseUrl;

        Google(String apiKey, String baseUrl) {
            this.apiKey = apiKey;
            this.baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://translation.googleapis.com" : baseUrl.replaceAll("/+$", "");
        }

        @Override public String name() { return "GOOGLE"; }

        @Override
        public List<String> translate(List<String> texts, String target) {
            String body = JSON.writeValueAsString(Map.of("q", texts, "target", target, "format", "text"));
            JsonNode n = JSON.readTree(post(baseUrl + "/language/translate/v2?key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8), Map.of(), body));
            JsonNode arr = n.path("data").path("translations");
            if (!arr.isArray() || arr.size() != texts.size()) throw new IllegalStateException("Unexpected translation answer");
            List<String> out = new ArrayList<>();
            for (JsonNode t : arr) out.add(t.path("translatedText").asString());
            return out;
        }
    }

    /** https://learn.microsoft.com/azure/ai-services/translator/reference/v3-0-translate */
    static final class Azure implements TranslationProvider {
        private final String apiKey;
        private final String region;
        private final String baseUrl;

        Azure(String apiKey, String region, String baseUrl) {
            this.apiKey = apiKey;
            this.region = region;
            this.baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.cognitive.microsofttranslator.com" : baseUrl.replaceAll("/+$", "");
        }

        @Override public String name() { return "AZURE"; }

        @Override
        public List<String> translate(List<String> texts, String target) {
            List<Map<String, String>> items = texts.stream().map(t -> Map.of("Text", t)).toList();
            Map<String, String> headers = new java.util.HashMap<>();
            headers.put("Ocp-Apim-Subscription-Key", apiKey);
            if (region != null && !region.isBlank()) headers.put("Ocp-Apim-Subscription-Region", region);
            JsonNode n = JSON.readTree(post(baseUrl + "/translate?api-version=3.0&to=" + URLEncoder.encode(target, StandardCharsets.UTF_8),
                    headers, JSON.writeValueAsString(items)));
            if (!n.isArray() || n.size() != texts.size()) throw new IllegalStateException("Unexpected translation answer");
            List<String> out = new ArrayList<>();
            for (JsonNode t : n) out.add(t.path("translations").path(0).path("text").asString());
            return out;
        }
    }
}
