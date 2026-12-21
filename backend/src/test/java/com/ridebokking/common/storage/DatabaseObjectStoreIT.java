package com.ridebokking.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.ApiException;
import com.ridebokking.testdata.TestAccounts;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

/** Uploads are kept in PostgreSQL (stored_files), so they survive a backend redeploy (Render wipes the disk). */
class DatabaseObjectStoreIT extends IntegrationTestBase {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 1, 2, 3};

    @Autowired ObjectStore store;
    @Autowired JdbcTemplate jdbc;

    @Test
    void databaseIsTheDefaultStorage() {
        assertThat(store.provider()).isEqualTo("DATABASE");
        assertThat(store.durable()).isTrue();
    }

    @Test
    void uploadedAdPhotoIsInTheDatabaseAndStillServedAfterARedeploy(@TempDir Path emptyDisk) throws Exception {
        String token = login(TestAccounts.CUSTOMER_3);
        var req = multipart("/api/ads/images").file(new MockMultipartFile("file", "x.png", "image/png", PNG));
        String url = read(mvc.perform(req.header("Authorization", "Bearer " + token)).andExpect(status().isOk()), "$.url");
        String name = url.substring(url.lastIndexOf('/') + 1);

        Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE file_key = ?", Integer.class, "ad-images/" + name);
        assertThat(rows).isEqualTo(1);

        // "Redeploy": a brand-new store with an empty disk still finds the photo, because it lives in the database.
        DatabaseObjectStore fresh = new DatabaseObjectStore(jdbc, 0, new LocalObjectStore(emptyDisk));
        assertThat(fresh.get("ad-images/" + name)).contains(PNG);

        // Same public address as before
        get(url, null).andExpect(status().isOk()).andExpect(content().bytes(PNG));
    }

    @Test
    void replaceAndDelete() {
        store.put("test-files/a1.png", new byte[] {1, 2}, "image/png");
        store.put("test-files/a1.png", new byte[] {3}, "image/png");
        assertThat(store.get("test-files/a1.png")).contains(new byte[] {3});
        store.delete("test-files/a1.png");
        assertThat(store.get("test-files/a1.png")).isEmpty();
        assertThatThrownBy(() -> store.get("../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void totalLimitStopsTheDatabaseFillingUp() {
        DatabaseObjectStore db = new DatabaseObjectStore(jdbc, 1, null);
        long used = db.totalBytes();
        DatabaseObjectStore small = new DatabaseObjectStore(jdbc, used + 10, null);
        small.put("test-files/q1.png", new byte[8], "image/png");
        // Replacing the same file counts only the new size
        small.put("test-files/q1.png", new byte[9], "image/png");
        assertThatThrownBy(() -> small.put("test-files/q2.png", new byte[5], "image/png"))
                .isInstanceOf(ApiException.class).hasMessageContaining("full");
        assertThat(small.get("test-files/q2.png")).isEmpty();
        small.delete("test-files/q1.png");
    }

    @Test
    void filesSavedEarlierOnDiskAreStillRead(@TempDir Path disk) throws Exception {
        Files.createDirectories(disk.resolve("driver-docs"));
        Files.write(disk.resolve("driver-docs/old1.pdf"), new byte[] {'%', 'P', 'D', 'F'});
        DatabaseObjectStore db = new DatabaseObjectStore(jdbc, 0, new LocalObjectStore(disk));
        assertThat(db.get("driver-docs/old1.pdf")).contains(new byte[] {'%', 'P', 'D', 'F'});
        assertThat(db.get("driver-docs/none1.pdf")).isEmpty();
    }
}
