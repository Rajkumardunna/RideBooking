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

        /** City Admin delivery log: only people linked to the admin's cities (same rule as the City Admin user list). */
        @org.springframework.data.jpa.repository.Query(
                value = "select n.* from notifications n where n.user_id in (select u.id from users u where "
                        + com.ridebokking.user.UserRepository.CITY_LINK + ") order by n.created_at desc",
                countQuery = "select count(*) from notifications n where n.user_id in (select u.id from users u where "
                        + com.ridebokking.user.UserRepository.CITY_LINK + ")",
                nativeQuery = true)
        Page<Notification> findForCities(@org.springframework.data.repository.query.Param("cities") List<Long> cities, Pageable p);
        long countByStatus(String status);
    }

    public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplate, Long> {
        List<NotificationTemplate> findByCodeAndLanguageCodeAndActiveTrue(String code, String languageCode);
        List<NotificationTemplate> findAllByOrderByCodeAscChannelAscLanguageCodeAsc();
    }
}
