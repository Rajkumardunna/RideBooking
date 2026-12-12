package com.ridebokking.notification;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public final class NotificationRepositories {
    private NotificationRepositories() {}

    public interface NotificationRepository extends JpaRepository<Notification, Long> {
        Page<Notification> findByUserIdAndChannelOrderByCreatedAtDesc(Long userId, String channel, Pageable p);
        long countByUserIdAndChannelAndReadAtIsNull(Long userId, String channel);
        List<Notification> findByUserIdAndCode(Long userId, String code);
        Page<Notification> findAllByOrderByCreatedAtDesc(Pageable p);
        long countByStatus(String status);
    }

    public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplate, Long> {
        List<NotificationTemplate> findByCodeAndLanguageCodeAndActiveTrue(String code, String languageCode);
        List<NotificationTemplate> findAllByOrderByCodeAscChannelAscLanguageCodeAsc();
    }
}
