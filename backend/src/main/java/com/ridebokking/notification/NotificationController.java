package com.ridebokking.notification;

import com.ridebokking.common.ApiException;
import com.ridebokking.notification.NotificationRepositories.NotificationRepository;
import com.ridebokking.security.CurrentUser;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** In-app notification inbox for the logged-in user. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository repo;

    public NotificationController(NotificationRepository repo) {
        this.repo = repo;
    }

    @GetMapping
    public Page<Notification> inbox(@RequestParam(defaultValue = "0") int page) {
        return repo.findByUserIdAndChannelOrderByCreatedAtDesc(CurrentUser.id(), "IN_APP", PageRequest.of(page, 30));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() {
        return Map.of("count", repo.countByUserIdAndChannelAndReadAtIsNull(CurrentUser.id(), "IN_APP"));
    }

    @PostMapping("/{id}/read")
    @Transactional
    public Notification markRead(@PathVariable Long id) {
        Notification n = repo.findById(id).filter(x -> x.getUserId().equals(CurrentUser.id()))
                .orElseThrow(() -> ApiException.notFound("Notification"));
        if (n.getReadAt() == null) {
            n.setReadAt(Instant.now());
            n.setStatus("READ");
        }
        return n;
    }
}
