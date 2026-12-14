package com.ridebokking.common.storage;

import java.util.Optional;

/**
 * Private file storage for uploads (driver and vehicle documents). Keys are server-made
 * ("driver-docs/&lt;random&gt;.pdf"); user file names are never used. Files are never public: they are read back only
 * through the API after an owner/admin check.
 */
public interface ObjectStore {

    /** LOCAL or S3. */
    String provider();

    /** True when files survive a backend redeploy (S3-compatible storage). Local disk on a host does not. */
    boolean durable();

    void put(String key, byte[] data, String contentType);

    Optional<byte[]> get(String key);

    void delete(String key);
}
