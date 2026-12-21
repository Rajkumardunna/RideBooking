package com.ridebokking.driver;

import com.ridebokking.common.ApiException;
import com.ridebokking.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import com.ridebokking.common.storage.ObjectStore;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores driver/vehicle documents safely:
 *  - only JPG, PNG and PDF, checked by the first bytes of the file (not by the name the user sent),
 *  - size limit from rb.upload.max-bytes,
 *  - stored under a random name in the private ObjectStore (local folder, or S3-compatible bucket so documents
 *    survive redeploys); the user's file name is never used as a key,
 *  - files are only served back through the API after an owner/admin check.
 */
@Component
public class DocumentStorage {

    public record Stored(String storedName, String contentType, long size) {}

    static final String FOLDER = "driver-docs";

    private static final Logger log = LoggerFactory.getLogger(DocumentStorage.class);

    private final ObjectStore store;
    private final long maxBytes;

    public DocumentStorage(AppProperties props, ObjectStore store) {
        this.store = store;
        this.maxBytes = props.upload().maxBytes();
    }

    /** LOCAL or S3, and whether files survive a redeploy (shown to Super Admin). */
    public String provider() { return store.provider(); }

    public boolean durable() { return store.durable(); }

    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a file");
        if (file.getSize() > maxBytes) throw ApiException.badRequest("FILE_TOO_LARGE", "File is too large (max " + (maxBytes / 1024 / 1024) + " MB)");
        byte[] data;
        try (InputStream in = file.getInputStream()) {
            data = in.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE));
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The file could not be read");
        }
        return storeBytes(data);
    }

    /** Same checks as store(), for data already in memory (also used by the testing seeder). */
    public Stored storeBytes(byte[] data) {
        if (data == null || data.length == 0) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a file");
        if (data.length > maxBytes) throw ApiException.badRequest("FILE_TOO_LARGE", "File is too large (max " + (maxBytes / 1024 / 1024) + " MB)");
        String type = detect(data, Math.min(8, data.length));
        if (type == null) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only JPG, PNG or PDF files are allowed");
        String ext = switch (type) { case "image/jpeg" -> ".jpg"; case "image/png" -> ".png"; default -> ".pdf"; };
        String name = UUID.randomUUID().toString().replace("-", "") + ext;
        try {
            store.put(FOLDER + "/" + name, data, type);
        } catch (ApiException e) {
            throw e; // e.g. STORAGE_FULL
        } catch (RuntimeException e) {
            // The user sees a friendly message; the real cause (folder not writable, bucket keys wrong ...) goes to the log.
            log.error("Document storage ({}) could not save {}: {}", store.provider(), name, e.toString(), e);
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                    "The document could not be saved right now. Please try again.");
        }
        return new Stored(name, type, data.length);
    }

    /** File content for an authorised download (the caller has already checked owner/admin rights). */
    public byte[] read(String storedName) {
        if (storedName == null || !storedName.matches("[a-f0-9]{32}\\.(jpg|png|pdf)")) throw ApiException.notFound("File");
        return store.get(FOLDER + "/" + storedName).orElseThrow(() -> ApiException.notFound("File"));
    }

    /** Magic bytes: JPEG FF D8 FF, PNG 89 50 4E 47 0D 0A 1A 0A, PDF %PDF. */
    static String detect(byte[] b, int n) {
        if (n >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (n >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return "image/png";
        if (n >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        return null;
    }
}
