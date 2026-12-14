package com.ridebokking.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.storage.ObjectStore;
import com.ridebokking.config.AppProperties;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Upload rules for driver documents, independent of where files are kept (local disk or S3/R2). */
class DocumentStorageTest {

    static class MemoryStore implements ObjectStore {
        final Map<String, byte[]> files = new HashMap<>();
        boolean broken;
        @Override public String provider() { return "MEMORY"; }
        @Override public boolean durable() { return true; }
        @Override public void put(String key, byte[] data, String contentType) {
            if (broken) throw new IllegalStateException("bucket unreachable");
            files.put(key, data);
        }
        @Override public Optional<byte[]> get(String key) { return Optional.ofNullable(files.get(key)); }
        @Override public void delete(String key) { files.remove(key); }
    }

    private static final byte[] PDF = "%PDF-1.4 test".getBytes();
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};

    private final MemoryStore store = new MemoryStore();
    private final DocumentStorage docs = new DocumentStorage(
            new AppProperties("testing", null, null, null, null, new AppProperties.Upload("unused", 64)), store);

    private static String code(Runnable r) {
        try { r.run(); return "none"; } catch (ApiException e) { return e.getCode(); }
    }

    @Test
    void typeIsDecidedByContentNotByName() {
        var s = docs.storeBytes(PNG);
        assertThat(s.contentType()).isEqualTo("image/png");
        assertThat(s.storedName()).matches("[a-f0-9]{32}\\.png");
        assertThat(store.files).containsKey("driver-docs/" + s.storedName());
        assertThat(code(() -> docs.storeBytes("<html>not a pdf</html>".getBytes()))).isEqualTo("FILE_TYPE_NOT_ALLOWED");
        assertThat(code(() -> docs.storeBytes(new byte[0]))).isEqualTo("FILE_REQUIRED");
        assertThat(code(() -> docs.storeBytes(new byte[65]))).isEqualTo("FILE_TOO_LARGE");
    }

    @Test
    void downloadsAcceptOnlyServerMadeNames() {
        var s = docs.storeBytes(PDF);
        assertThat(docs.read(s.storedName())).isEqualTo(PDF);
        assertThatThrownBy(() -> docs.read("../../etc/passwd")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> docs.read("driver-docs/" + s.storedName())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> docs.read("0".repeat(32) + ".pdf")).isInstanceOf(ApiException.class); // not stored
    }

    @Test
    void storageOutageIsAClear503NotALostFile() {
        store.broken = true;
        assertThat(code(() -> docs.storeBytes(PDF))).isEqualTo("STORAGE_UNAVAILABLE");
        assertThat(store.files).isEmpty();
    }
}
