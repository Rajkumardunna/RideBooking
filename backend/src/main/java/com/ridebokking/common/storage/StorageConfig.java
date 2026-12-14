package com.ridebokking.common.storage;

import com.ridebokking.config.AppProperties;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RB_STORAGE_PROVIDER = LOCAL (folder rb.upload.dir, default) or S3 (any S3-compatible private bucket).
 * A hosted DEV/production server on LOCAL logs a warning on every start: its documents are lost at redeploy (gap C4).
 */
@Configuration
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean
    public ObjectStore objectStore(AppProperties props,
                                   @Value("${rb.storage.provider:LOCAL}") String provider,
                                   @Value("${rb.storage.s3.endpoint:}") String endpoint,
                                   @Value("${rb.storage.s3.bucket:}") String bucket,
                                   @Value("${rb.storage.s3.region:auto}") String region,
                                   @Value("${rb.storage.s3.access-key:}") String accessKey,
                                   @Value("${rb.storage.s3.secret-key:}") String secretKey) {
        if ("S3".equalsIgnoreCase(provider == null ? "" : provider.trim())) {
            log.info("Document storage: S3-compatible bucket (durable)");
            return new S3ObjectStore(endpoint, bucket, region, accessKey, secretKey);
        }
        if (!props.isTesting()) {
            log.warn("Document storage is LOCAL disk on a {} server: uploaded documents are LOST at the next redeploy. "
                    + "Set RB_STORAGE_PROVIDER=S3 with a private bucket.", props.environmentLabel());
        }
        return new LocalObjectStore(Path.of(props.upload().dir()));
    }
}
