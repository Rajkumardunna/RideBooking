package com.ridebokking.support;

import com.ridebokking.support.SupportEntities.*;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public final class SupportRepositories {
    private SupportRepositories() {}

    public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {
        Page<SupportTicket> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable p);

        @Query("""
            select t from SupportTicket t
            where (:status is null or t.status = :status) and (:category is null or t.category = :category)
              and (:assignedTo is null or t.assignedTo = :assignedTo)
            order by case t.priority when 'URGENT' then 0 when 'HIGH' then 1 when 'NORMAL' then 2 else 3 end, t.createdAt desc
            """)
        Page<SupportTicket> search(String status, String category, Long assignedTo, Pageable p);
    }

    public interface TicketMessageRepository extends JpaRepository<TicketMessage, Long> {
        List<TicketMessage> findByTicketIdOrderByCreatedAtAsc(Long ticketId);
    }

    public interface TrustedContactRepository extends JpaRepository<TrustedContact, Long> {
        List<TrustedContact> findByUserIdOrderByCreatedAtAsc(Long userId);
        long countByUserId(Long userId);
        boolean existsByUserIdAndPhone(Long userId, String phone);
    }

    public interface SosIncidentRepository extends JpaRepository<SosIncident, Long> {
        List<SosIncident> findByUserIdOrderByCreatedAtDesc(Long userId);

        @Query("select s from SosIncident s where (:status is null or s.status = :status) order by case s.status when 'OPEN' then 0 when 'ACKNOWLEDGED' then 1 else 2 end, s.createdAt desc")
        Page<SosIncident> search(String status, Pageable p);
    }

    public interface SosContactAlertRepository extends JpaRepository<SosContactAlert, Long> {
        List<SosContactAlert> findByIncidentIdOrderByIdAsc(Long incidentId);
    }

    public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {
        List<UserBlock> findByBlockerIdOrderByCreatedAtDesc(Long blockerId);
        Optional<UserBlock> findByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

        @Query("select count(b) > 0 from UserBlock b where (b.blockerId = :a and b.blockedId = :b) or (b.blockerId = :b and b.blockedId = :a)")
        boolean blockedEitherWay(Long a, Long b);
    }

    public interface UserReportRepository extends JpaRepository<UserReport, Long> {
        List<UserReport> findByReporterIdOrderByCreatedAtDesc(Long reporterId);

        @Query("select r from UserReport r where (:status is null or r.status = :status) order by r.createdAt desc")
        Page<UserReport> search(String status, Pageable p);

        long countByReportedIdAndStatusNot(Long reportedId, String status);
    }

    public interface ChatbotIntentRepository extends JpaRepository<ChatbotIntent, Long> {
        List<ChatbotIntent> findByRoleAndLanguageCodeAndActiveTrueOrderBySortOrderAsc(String role, String languageCode);
        List<ChatbotIntent> findAllByOrderByRoleAscSortOrderAscLanguageCodeAsc();
    }
}
