package com.ridebokking.common.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Records who changed what. Use for every sensitive Admin or money change:
 * actor, action, old value, new value, reason and time.
 */
@Service
public class AuditService {

    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    /** Joins the caller's transaction, so the audit row is saved only if the change is saved. */
    @Transactional(propagation = Propagation.REQUIRED)
    public AuditLog record(Long actorUserId, String action, String entityType, Object entityId,
                           Object oldValue, Object newValue, String reason) {
        AuditLog a = new AuditLog();
        a.setActorUserId(actorUserId);
        a.setAction(action);
        a.setEntityType(entityType);
        a.setEntityId(entityId == null ? null : String.valueOf(entityId));
        a.setOldValue(oldValue == null ? null : truncate(String.valueOf(oldValue)));
        a.setNewValue(newValue == null ? null : truncate(String.valueOf(newValue)));
        a.setReason(reason);
        a.setIpAddress(currentIp());
        return repo.save(a);
    }

    private static String truncate(String s) {
        return s.length() > 4000 ? s.substring(0, 4000) : s;
    }

    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }
}
