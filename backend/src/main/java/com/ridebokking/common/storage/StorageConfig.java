package com.ridebokking.common.storage;

import com.ridebokking.config.AppProperties;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * RB_STORAGE_PROVIDER = DATABASE (default: table stored_files in PostgreSQL, survives redeploys, no extra account),
 * S3 (any S3-compatible private bucket, best for many or large files) or LOCAL (folder rb.upload.dir, for a developer PC).
 * A hosted DEV/production server on LOCAL logs a warning on every start: its documents are lost at redeploy (gap C4).
 */
@Configuration
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean
    public ObjectStore objectStore(AppProperties props, JdbcTemplate jdbc,
                                   @Value("${rb.storage.provider:DATABASE}") String provider,
                                   @Value("${rb.storage.database.max-total-mb:400}") long maxTotalMb,
                                   @Value("${rb.storage.s3.endpoint:}") String endpoint,
                                   @Value("${rb.storage.s3.bucket:}") String bucket,
                                   @Value("${rb.storage.s3.region:auto}") String region,
                                   @Value("${rb.storage.s3.access-key:}") String accessKey,
                                   @Value("${rb.storage.s3.secret-key:}") String secretKey) {
        if ("S3".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Document storage: S3-compatible bucket (durable)");
            return new S3ObjectStore(endpoint, bucket, region, accessKey, secretKey);
        }
        Path dir = Path.of(props.upload().dir()).toAbsolutePath().normalize();
        if (!"LOCAL".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Document storage: PostgreSQL table stored_files (durable, limit {} MB in total)", maxTotalMb);
            return new DatabaseObjectStore(jdbc, Math.max(0, maxTotalMb) * 1024 * 1024, new LocalObjectStore(dir));
        }
        if (!props.isTesting()) {
            log.warn("Document storage is LOCAL disk on a {} server: uploaded documents are LOST at the next redeploy. "
                    + "Set RB_STORAGE_PROVIDER=DATABASE (default) or S3.", props.environmentLabel());
        }
        try {
            java.nio.file.Files.createDirectories(dir);
            if (!java.nio.file.Files.isWritable(dir)) throw new java.io.IOException("not writable");
        } catch (java.io.IOException | RuntimeException e) {
            log.error("Document upload folder {} cannot be written ({}): driver/vehicle document uploads will fail. "
                    + "Give the app user write access, set RB_UPLOAD_DIR to a writable folder, or use RB_STORAGE_PROVIDER=S3.",
                    dir, e.toString());
        }
        return new LocalObjectStore(dir);
    }
}
