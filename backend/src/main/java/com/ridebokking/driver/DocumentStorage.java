package com.ridebokking.driver;

import com.ridebokking.common.ApiException;
import com.ridebokking.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores driver/vehicle documents safely:
 *  - only JPG, PNG and PDF, checked by the first bytes of the file (not by the name the user sent),
 *  - size limit from rb.upload.max-bytes,
 *  - stored under a random name in rb.upload.dir/driver-docs (the user's file name is never used as a path),
 *  - files are only served back through the API after an owner/admin check.
 */
@Component
public class DocumentStorage {

    public record Stored(String storedName, String contentType, long size) {}

    private final Path dir;
    private final long maxBytes;

    public DocumentStorage(AppProperties props) {
        this.dir = Path.of(props.upload().dir(), "driver-docs").toAbsolutePath().normalize();
        this.maxBytes = props.upload().maxBytes();
    }

    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a file");
        if (file.getSize() > maxBytes) throw ApiException.badRequest("FILE_TOO_LARGE", "File is too large (max " + (maxBytes / 1024 / 1024) + " MB)");
        byte[] head = new byte[8];
        int n;
        try (InputStream in = file.getInputStream()) {
            n = in.readNBytes(head, 0, 8);
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The file could not be read");
        }
        String type = detect(head, n);
        if (type == null) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only JPG, PNG or PDF files are allowed");
        String ext = switch (type) { case "image/jpeg" -> ".jpg"; case "image/png" -> ".png"; default -> ".pdf"; };
        String name = UUID.randomUUID().toString().replace("-", "") + ext;
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(name).normalize();
            if (!target.startsWith(dir)) throw new IllegalStateException("bad path");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the document", e);
        }
        return new Stored(name, type, file.getSize());
    }

    /** Same checks as store(), for data already in memory (used by the testing seeder). */
    public Stored storeBytes(byte[] data) {
        if (data == null || data.length == 0) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a file");
        if (data.length > maxBytes) throw ApiException.badRequest("FILE_TOO_LARGE", "File is too large");
        String type = detect(data, Math.min(8, data.length));
        if (type == null) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only JPG, PNG or PDF files are allowed");
        String ext = switch (type) { case "image/jpeg" -> ".jpg"; case "image/png" -> ".png"; default -> ".pdf"; };
        String name = UUID.randomUUID().toString().replace("-", "") + ext;
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(name).normalize(), data);
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the document", e);
        }
        return new Stored(name, type, data.length);
    }

    public Path path(String storedName) {
        if (storedName == null || !storedName.matches("[a-f0-9]{32}\\.(jpg|png|pdf)")) throw ApiException.notFound("File");
        Path p = dir.resolve(storedName).normalize();
        if (!p.startsWith(dir) || !Files.exists(p)) throw ApiException.notFound("File");
        return p;
    }

    /** Magic bytes: JPEG FF D8 FF, PNG 89 50 4E 47 0D 0A 1A 0A, PDF %PDF. */
    static String detect(byte[] b, int n) {
        if (n >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (n >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return "image/png";
        if (n >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        return null;
    }
}
