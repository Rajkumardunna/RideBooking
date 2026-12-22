package com.ridebokking.ads;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.common.storage.ObjectStore;
import com.ridebokking.security.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps ad uploads (photos, videos, payment screenshots) from filling the shared file storage:
 * a limit per person per 24 hours (ads.upload_daily_limit), and removal of files that nothing uses after
 * ads.unused_upload_days. Only files recorded in ad_uploads (V36 and later) are ever removed.
 */
@Service
public class AdUploads {

    static final String LIMIT_KEY = "ads.upload_daily_limit";
    static final String UNUSED_DAYS_KEY = "ads.unused_upload_days";

    private static final Logger log = LoggerFactory.getLogger(AdUploads.class);

    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final ObjectStore store;
    private final TransactionTemplate tx;

    public AdUploads(JdbcTemplate jdbc, SettingsService settings, ObjectStore store, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.store = store;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Runs one upload for this person. {@code save} stores the file and returns its address or name; the last part is
     * the stored file name. Uploads of one person run one after another, so parallel requests cannot pass the limit.
     */
    public String save(Long userId, String folder, long size, Supplier<String> save) {
        return tx.execute(s -> {
            jdbc.query("SELECT pg_advisory_xact_lock(hashtext('ad-upload'), ?)", rs -> { }, userId.intValue());
            int limit = Math.max(1, Math.min(1000, settings.getInt(LIMIT_KEY, 20)));
            if (!CurrentUser.require().isSuperAdmin() && countLastDay(userId) >= limit) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "UPLOAD_LIMIT",
                        "You can upload up to " + limit + " files in 24 hours. Please try again tomorrow.");
            }
            String saved = save.get();
            jdbc.update("INSERT INTO ad_uploads (user_id, file_key, size_bytes) VALUES (?, ?, ?)",
                    userId, folder + "/" + saved.substring(saved.lastIndexOf('/') + 1), size);
            return saved;
        });
    }

    private long countLastDay(Long userId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM ad_uploads WHERE user_id = ? AND created_at > ?", Long.class,
                userId, Timestamp.from(Instant.now().minus(Duration.ofHours(24))));
        return n == null ? 0 : n;
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 300_000)
    public void cleanUpOnSchedule() {
        try {
            removeUnused(Instant.now());
        } catch (RuntimeException e) {
            log.warn("Unused ad file clean-up failed: {}", e.getMessage());
        }
    }

    /** Deletes recorded files older than the setting that no ad, waiting edit, banner, setting or page mentions. */
    public int removeUnused(Instant now) {
        int days = Math.min(365, settings.getInt(UNUSED_DAYS_KEY, 3));
        if (days < 1) return 0;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT u.id, u.file_key FROM ad_uploads u
                CROSS JOIN LATERAL (SELECT substring(u.file_key from '[^/]+$') AS name) f
                WHERE u.deleted_at IS NULL AND u.created_at < ?
                  AND NOT EXISTS (SELECT 1 FROM advertiser_ads a WHERE position(f.name in concat_ws(' ', a.image_url, a.pending_image_url,
                        a.video_url, a.pending_video_url, a.payment_proof)) > 0)
                  AND NOT EXISTS (SELECT 1 FROM home_banners b WHERE position(f.name in concat_ws(' ', b.image_url, b.video_url)) > 0)
                  AND NOT EXISTS (SELECT 1 FROM system_settings s WHERE position(f.name in s.value) > 0)
                  AND NOT EXISTS (SELECT 1 FROM site_content c WHERE position(f.name in c.body) > 0)
                ORDER BY u.id LIMIT 200
                """, Timestamp.from(now.minus(Duration.ofDays(days))));
        for (Map<String, Object> r : rows) {
            store.delete((String) r.get("file_key"));
            jdbc.update("UPDATE ad_uploads SET deleted_at = now() WHERE id = ?", r.get("id"));
        }
        if (!rows.isEmpty()) log.info("Removed {} unused ad file(s)", rows.size());
        return rows.size();
    }
}
