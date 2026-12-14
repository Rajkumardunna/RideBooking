package com.ridebokking.common.storage;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Optional;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * S3-compatible private bucket (AWS S3, Cloudflare R2, Backblaze B2, MinIO ...), path-style URLs, AWS Signature V4.
 * No SDK: three calls (PUT, GET, DELETE) signed here. The bucket must stay private; files are served by the API.
 */
public class S3ObjectStore implements ObjectStore {

    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final String EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private final URI endpoint;
    private final String bucket;
    private final String region;
    private final String accessKey;
    private final String secretKey;
    private final HttpClient http;
    private final Clock clock;

    public S3ObjectStore(String endpoint, String bucket, String region, String accessKey, String secretKey) {
        this(endpoint, bucket, region, accessKey, secretKey, Clock.systemUTC());
    }

    S3ObjectStore(String endpoint, String bucket, String region, String accessKey, String secretKey, Clock clock) {
        if (blank(endpoint) || blank(bucket) || blank(accessKey) || blank(secretKey)) {
            throw new IllegalStateException("S3 storage needs RB_STORAGE_S3_ENDPOINT, _BUCKET, _ACCESS_KEY and _SECRET_KEY");
        }
        if (!endpoint.startsWith("https://") && !endpoint.startsWith("http://127.0.0.1") && !endpoint.startsWith("http://localhost")) {
            throw new IllegalStateException("S3 endpoint must use https");
        }
        this.endpoint = URI.create(endpoint.replaceAll("/+$", ""));
        this.bucket = bucket.trim();
        this.region = blank(region) ? "auto" : region.trim();
        this.accessKey = accessKey.trim();
        this.secretKey = secretKey.trim();
        this.clock = clock;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override public String provider() { return "S3"; }

    @Override public boolean durable() { return true; }

    @Override
    public void put(String key, byte[] data, String contentType) {
        HttpResponse<byte[]> r = send("PUT", key, data, contentType);
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("Storage upload failed (HTTP " + r.statusCode() + ")");
    }

    @Override
    public Optional<byte[]> get(String key) {
        HttpResponse<byte[]> r = send("GET", key, null, null);
        if (r.statusCode() == 404) return Optional.empty();
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("Storage read failed (HTTP " + r.statusCode() + ")");
        return Optional.of(r.body());
    }

    @Override
    public void delete(String key) {
        HttpResponse<byte[]> r = send("DELETE", key, null, null);
        if (r.statusCode() / 100 != 2 && r.statusCode() != 404) throw new IllegalStateException("Storage delete failed (HTTP " + r.statusCode() + ")");
    }

    private HttpResponse<byte[]> send(String method, String key, byte[] body, String contentType) {
        ObjectKeys.check(key);
        String path = "/" + bucket + "/" + key; // keys are already URL-safe (checked above)
        String host = endpoint.getHost() + (endpoint.getPort() > 0 ? ":" + endpoint.getPort() : "");
        String payloadHash = body == null ? EMPTY_SHA256 : sha256Hex(body);
        ZonedDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC);
        TreeMap<String, String> headers = new TreeMap<>();
        headers.put("host", host);
        headers.put("x-amz-content-sha256", payloadHash);
        headers.put("x-amz-date", AMZ_DATE.format(now));
        if (contentType != null) headers.put("content-type", contentType);
        String auth = authorization(method, path, "", headers, payloadHash, now, accessKey, secretKey, region);
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(endpoint + path)).timeout(Duration.ofSeconds(30))
                .header("Authorization", auth)
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", headers.get("x-amz-date"));
        if (contentType != null) b.header("Content-Type", contentType);
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        try {
            return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Storage is not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    /** AWS Signature V4 Authorization header value. Headers: lower-case names, sorted. */
    static String authorization(String method, String path, String query, TreeMap<String, String> headers, String payloadHash,
                                ZonedDateTime now, String accessKey, String secretKey, String region) {
        String amzDate = AMZ_DATE.format(now);
        String day = amzDate.substring(0, 8);
        StringBuilder canonHeaders = new StringBuilder();
        headers.forEach((k, v) -> canonHeaders.append(k).append(':').append(v.trim()).append('\n'));
        String signed = String.join(";", headers.keySet());
        String canonical = method + "\n" + path + "\n" + query + "\n" + canonHeaders + "\n" + signed + "\n" + payloadHash;
        String scope = day + "/" + region + "/s3/aws4_request";
        String toSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + sha256Hex(canonical.getBytes(StandardCharsets.UTF_8));
        byte[] k = hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), day);
        k = hmac(k, region);
        k = hmac(k, "s3");
        k = hmac(k, "aws4_request");
        String signature = HexFormat.of().formatHex(hmac(k, toSign));
        return "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + scope + ", SignedHeaders=" + signed + ", Signature=" + signature;
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
