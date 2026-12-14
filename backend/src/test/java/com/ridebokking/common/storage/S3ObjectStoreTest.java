package com.ridebokking.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class S3ObjectStoreTest {

    /** AWS's published Signature V4 example ("GET Object", examplebucket, 2013-05-24). */
    @Test
    void signatureMatchesTheAwsExample() {
        TreeMap<String, String> h = new TreeMap<>();
        h.put("host", "examplebucket.s3.amazonaws.com");
        h.put("range", "bytes=0-9");
        h.put("x-amz-content-sha256", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        h.put("x-amz-date", "20130524T000000Z");
        String auth = S3ObjectStore.authorization("GET", "/test.txt", "", h,
                "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                ZonedDateTime.of(2013, 5, 24, 0, 0, 0, 0, ZoneOffset.UTC),
                "AKIAIOSFODNN7EXAMPLE", "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY", "us-east-1");
        assertThat(auth).endsWith("Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41")
                .contains("SignedHeaders=host;range;x-amz-content-sha256;x-amz-date");
    }

    /**
     * Redeploy persistence: a file saved by one backend instance is read by a brand-new instance (new store object,
     * new local folder) because it lives in the bucket, not on the server's disk.
     */
    @Test
    void filesSurviveANewBackendInstance() throws Exception {
        Map<String, byte[]> bucket = new ConcurrentHashMap<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            String path = ex.getRequestURI().getPath();
            int code;
            byte[] out = new byte[0];
            if (auth == null || !auth.startsWith("AWS4-HMAC-SHA256 Credential=test-access/")) {
                code = 403;
            } else switch (ex.getRequestMethod()) {
                case "PUT" -> { bucket.put(path, ex.getRequestBody().readAllBytes()); code = 200; }
                case "GET" -> { out = bucket.get(path); code = out == null ? 404 : 200; if (out == null) out = new byte[0]; }
                case "DELETE" -> { bucket.remove(path); code = 204; }
                default -> code = 405;
            }
            ex.sendResponseHeaders(code, code == 204 ? -1 : out.length);
            if (code != 204) ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            byte[] pdf = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);
            new S3ObjectStore(url, "rb-dev-docs", "auto", "test-access", "test-secret").put("driver-docs/abc123.pdf", pdf, "application/pdf");
            assertThat(bucket).containsKey("/rb-dev-docs/driver-docs/abc123.pdf");
            S3ObjectStore afterRedeploy = new S3ObjectStore(url, "rb-dev-docs", "auto", "test-access", "test-secret");
            assertThat(afterRedeploy.get("driver-docs/abc123.pdf")).contains(pdf);
            assertThat(afterRedeploy.get("driver-docs/missing00.pdf")).isEmpty();
            afterRedeploy.delete("driver-docs/abc123.pdf");
            assertThat(afterRedeploy.get("driver-docs/abc123.pdf")).isEmpty();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void unsafeKeysAndPlainHttpAreRefused() throws Exception {
        assertThatThrownBy(() -> new S3ObjectStore("http://bucket.example.com", "b", "auto", "a", "s"))
                .hasMessageContaining("https");
        Path dir = Files.createTempDirectory("rbstore");
        LocalObjectStore local = new LocalObjectStore(dir);
        assertThatThrownBy(() -> local.put("../etc/passwd.txt", new byte[]{1}, "text/plain")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> local.put("driver-docs/../../x.pdf", new byte[]{1}, "text/plain")).isInstanceOf(IllegalArgumentException.class);
        local.put("driver-docs/ok.pdf", new byte[]{1, 2}, "application/pdf");
        assertThat(local.get("driver-docs/ok.pdf")).isPresent();
        assertThat(local.durable()).isFalse();
    }
}
