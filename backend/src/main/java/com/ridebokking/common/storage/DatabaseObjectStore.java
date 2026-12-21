package com.ridebokking.common.storage;

import com.ridebokking.common.ApiException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Files kept in the PostgreSQL table stored_files (V28). They survive a redeploy because they live in the database,
 * not on the server's disk, and need no extra account. Meant for small files (ad photos up to 2 MB, documents up to
 * rb.upload.max-bytes); a total limit (rb.storage.database.max-total-mb) keeps a small database (Render free = 1 GB)
 * from filling up.
 * Optional {@code legacy}: files saved earlier on local disk are still read from there if they are not in the table.
 */
public class DatabaseObjectStore implements ObjectStore {

    private final JdbcTemplate jdbc;
    private final long maxTotalBytes;
    private final ObjectStore legacy;

    public DatabaseObjectStore(JdbcTemplate jdbc, long maxTotalBytes, ObjectStore legacy) {
        this.jdbc = jdbc;
        this.maxTotalBytes = maxTotalBytes;
        this.legacy = legacy;
    }

    @Override public String provider() { return "DATABASE"; }

    @Override public boolean durable() { return true; }

    /** Bytes of all stored files together. */
    public long totalBytes() {
        Long total = jdbc.queryForObject("SELECT COALESCE(SUM(size_bytes), 0) FROM stored_files", Long.class);
        return total == null ? 0 : total;
    }

    @Override
    public void put(String key, byte[] data, String contentType) {
        ObjectKeys.check(key);
        if (maxTotalBytes > 0) {
            Long old = jdbc.query("SELECT size_bytes FROM stored_files WHERE file_key = ?",
                    rs -> rs.next() ? rs.getLong(1) : 0L, key);
            if (totalBytes() - (old == null ? 0 : old) + data.length > maxTotalBytes) {
                throw new ApiException(HttpStatus.INSUFFICIENT_STORAGE, "STORAGE_FULL",
                        "File storage is full. Please contact RideBooking support.");
            }
        }
        jdbc.update("INSERT INTO stored_files (file_key, content_type, size_bytes, data) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT (file_key) DO UPDATE SET content_type = EXCLUDED.content_type, "
                        + "size_bytes = EXCLUDED.size_bytes, data = EXCLUDED.data, created_at = now()",
                key, contentType == null ? "application/octet-stream" : contentType, data.length, data);
    }

    @Override
    public Optional<byte[]> get(String key) {
        ObjectKeys.check(key);
        List<byte[]> rows = jdbc.query("SELECT data FROM stored_files WHERE file_key = ?", (rs, i) -> rs.getBytes(1), key);
        if (!rows.isEmpty()) return Optional.of(rows.get(0));
        if (legacy != null) {
            try {
                return legacy.get(key);
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    @Override
    public void delete(String key) {
        ObjectKeys.check(key);
        jdbc.update("DELETE FROM stored_files WHERE file_key = ?", key);
        if (legacy != null) {
            try { legacy.delete(key); } catch (RuntimeException ignored) { /* old disk copy is optional */ }
        }
    }
}
