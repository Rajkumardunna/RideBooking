package com.ridebokking.ads;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.storage.ObjectStore;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Photos for ads. Only JPG and PNG (checked by the first bytes), at most {@link #MAX_BYTES}, saved under a random name.
 * Ad photos ("ad-images") are public: they are shown on the home screens. Payment screenshots ("ad-proofs") are
 * private and only Super Admin can open them.
 * Stored in the database by default (RB_STORAGE_PROVIDER=DATABASE), so they survive redeploys; only LOCAL disk
 * storage loses them.
 */
@Component
public class AdImageStorage {

    static final long MAX_BYTES = 2L * 1024 * 1024;
    static final String IMAGES = "ad-images";
    static final String PROOFS = "ad-proofs";
    private static final String NAME = "[a-f0-9]{32}\\.(jpg|png)";

    private static final Logger log = LoggerFactory.getLogger(AdImageStorage.class);

    private final ObjectStore store;

    public AdImageStorage(ObjectStore store) { this.store = store; }

    /** Saves a public ad photo; returns the address to use as imageUrl (/api/public/ad-images/name). */
    public String saveImage(MultipartFile file) { return "/api/public/ad-images/" + save(IMAGES, file); }

    /** Saves a private payment screenshot; returns its stored name. */
    public String saveProof(MultipartFile file) { return save(PROOFS, file); }

    public byte[] image(String name) { return read(IMAGES, name); }

    public byte[] proof(String name) { return read(PROOFS, name); }

    static String contentType(String name) { return name.endsWith(".png") ? "image/png" : "image/jpeg"; }

    private String save(String folder, MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a photo");
        if (file.getSize() > MAX_BYTES) throw ApiException.badRequest("FILE_TOO_LARGE", "Photo is too large (max 2 MB)");
        byte[] data;
        try (InputStream in = file.getInputStream()) {
            data = in.readNBytes((int) MAX_BYTES + 1);
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The photo could not be read");
        }
        return saveBytes(folder, data);
    }

    String saveBytes(String folder, byte[] data) {
        if (data == null || data.length == 0) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a photo");
        if (data.length > MAX_BYTES) throw ApiException.badRequest("FILE_TOO_LARGE", "Photo is too large (max 2 MB)");
        String ext = detect(data);
        if (ext == null) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only JPG or PNG photos are allowed");
        String name = UUID.randomUUID().toString().replace("-", "") + ext;
        try {
            store.put(folder + "/" + name, data, contentType(name));
        } catch (ApiException e) {
            throw e; // e.g. STORAGE_FULL
        } catch (RuntimeException e) {
            log.error("Ad photo storage ({}) could not save {}: {}", store.provider(), name, e.toString(), e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "The photo could not be saved right now. Please try again.");
        }
        return name;
    }

    private byte[] read(String folder, String name) {
        if (name == null || !name.matches(NAME)) throw ApiException.notFound("Photo");
        return store.get(folder + "/" + name).orElseThrow(() -> ApiException.notFound("Photo"));
    }

    /** JPEG FF D8 FF, PNG 89 50 4E 47 0D 0A 1A 0A. */
    static String detect(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return ".jpg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return ".png";
        return null;
    }
}
