package com.ridebokking.localride;

import com.ridebokking.security.CurrentUser;
import java.util.Map;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Driver ringtone: Super Admin lists, uploads, chooses and deletes; the driver app downloads the uploaded file. */
@RestController
public class RideRingtoneController {

    public record ChooseRequest(String tone, String reason) {}

    private final RideRingtones ringtones;

    public RideRingtoneController(RideRingtones ringtones) { this.ringtones = ringtones; }

    @GetMapping("/api/admin/ringtones")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> list() { return ringtones.list(); }

    @PostMapping(value = "/api/admin/ringtones", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> upload(@RequestParam String name, @RequestParam("file") MultipartFile file) {
        return ringtones.upload(name, file, CurrentUser.id());
    }

    @PutMapping("/api/admin/ringtones/current")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> choose(@RequestBody ChooseRequest r) { return ringtones.choose(r.tone(), r.reason(), CurrentUser.id()); }

    @DeleteMapping("/api/admin/ringtones/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> delete(@PathVariable long id) { return ringtones.delete(id, CurrentUser.id()); }

    @GetMapping("/api/public/ringtones/{name}")
    public ResponseEntity<Resource> file(@PathVariable String name) {
        byte[] data = ringtones.file(name);
        return ResponseEntity.ok().header("Cache-Control", "public, max-age=604800, immutable")
                .contentType(MediaType.parseMediaType(RideRingtones.contentType(name))).body(new ByteArrayResource(data));
    }
}
