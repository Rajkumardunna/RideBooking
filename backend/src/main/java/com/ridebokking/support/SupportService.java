package com.ridebokking.support;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.security.AuthUser;
import com.ridebokking.support.SupportEntities.SupportTicket;
import com.ridebokking.support.SupportEntities.TicketMessage;
import com.ridebokking.support.SupportRepositories.SupportTicketRepository;
import com.ridebokking.support.SupportRepositories.TicketMessageRepository;
import com.ridebokking.user.Role;
import com.ridebokking.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Support tickets for customers, drivers and operator staff. */
@Service
public class SupportService {

    public static final Set<String> CATEGORIES = Set.of("BOOKING", "PAYMENT", "CANCELLATION", "REFUND", "TICKET",
            "SUBSCRIPTION", "EARNINGS", "DOCUMENTS", "RIDE", "OTHER");
    public static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");
    public static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");

    private final SupportTicketRepository tickets;
    private final TicketMessageRepository messages;
    private final UserRepository users;
    private final NotificationService notifications;
    private final AuditService audit;

    public SupportService(SupportTicketRepository tickets, TicketMessageRepository messages, UserRepository users,
                          NotificationService notifications, AuditService audit) {
        this.tickets = tickets;
        this.messages = messages;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    public record TicketView(SupportTicket ticket, List<TicketMessage> messages) {}

    @Transactional
    public SupportTicket create(AuthUser user, String asRole, String category, String subject, String description,
                                String priority, String relatedType, Long relatedId) {
        String cat = category == null ? "OTHER" : category.toUpperCase();
        if (!CATEGORIES.contains(cat)) throw ApiException.badRequest("INVALID_CATEGORY", "Unknown category");
        String role = asRole == null || asRole.isBlank() ? "CUSTOMER" : asRole.toUpperCase();
        switch (role) {
            case "CUSTOMER" -> { }
            case "DRIVER" -> { if (!user.has(Role.DRIVER)) throw ApiException.forbidden("You are not a driver"); }
            case "OPERATOR" -> { if (!user.has(Role.OPERATOR)) throw ApiException.forbidden("You are not operator staff"); }
            default -> throw ApiException.badRequest("INVALID_ROLE", "Role must be CUSTOMER, DRIVER or OPERATOR");
        }
        String prio = priority == null || priority.isBlank() ? "NORMAL" : priority.toUpperCase();
        // Customers cannot mark their own ticket URGENT; SOS is the urgent channel.
        if (!PRIORITIES.contains(prio) || "URGENT".equals(prio)) prio = "NORMAL";
        SupportTicket t = new SupportTicket();
        t.setTicketRef(Refs.next("TKT", 8));
        t.setUserId(user.id());
        t.setRequesterRole(role);
        t.setCategory(cat);
        t.setSubject(subject.trim());
        t.setDescription(description.trim());
        t.setPriority(prio);
        t.setRelatedType(relatedType);
        t.setRelatedId(relatedId);
        tickets.save(t);
        addMessage(t, user.id(), false, description.trim());
        notifications.notify(user.id(), "SUPPORT_UPDATE", Map.of("message", "Ticket " + t.getTicketRef() + " created. We will reply soon."),
                "Support ticket", "Ticket {ref} created".replace("{ref}", t.getTicketRef()));
        return t;
    }

    public TicketView view(SupportTicket t) {
        return new TicketView(t, messages.findByTicketIdOrderByCreatedAtAsc(t.getId()));
    }

    public SupportTicket own(Long ticketId, Long userId) {
        return tickets.findById(ticketId).filter(t -> t.getUserId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Ticket"));
    }

    public SupportTicket get(Long ticketId) {
        return tickets.findById(ticketId).orElseThrow(() -> ApiException.notFound("Ticket"));
    }

    @Transactional
    public TicketMessage userReply(Long ticketId, Long userId, String text) {
        SupportTicket t = own(ticketId, userId);
        if ("CLOSED".equals(t.getStatus())) throw ApiException.conflict("TICKET_CLOSED", "This ticket is closed. Please create a new ticket.");
        if ("RESOLVED".equals(t.getStatus())) t.setStatus("OPEN"); // the customer is not satisfied: reopen
        t.setUpdatedAt(Instant.now());
        return addMessage(t, userId, false, text);
    }

    @Transactional
    public SupportTicket userClose(Long ticketId, Long userId) {
        SupportTicket t = own(ticketId, userId);
        String old = t.getStatus();
        t.setStatus("CLOSED");
        t.setUpdatedAt(Instant.now());
        if (t.getResolvedAt() == null) t.setResolvedAt(Instant.now());
        audit.record(userId, "TICKET_CLOSED_BY_USER", "SUPPORT_TICKET", t.getId(), old, "CLOSED", null);
        return tickets.save(t);
    }

    @Transactional
    public TicketMessage staffReply(Long ticketId, Long staffId, String text) {
        SupportTicket t = get(ticketId);
        if ("CLOSED".equals(t.getStatus())) throw ApiException.conflict("TICKET_CLOSED", "This ticket is closed");
        if ("OPEN".equals(t.getStatus())) t.setStatus("IN_PROGRESS");
        if (t.getAssignedTo() == null) t.setAssignedTo(staffId);
        t.setUpdatedAt(Instant.now());
        TicketMessage m = addMessage(t, staffId, true, text);
        notifications.notify(t.getUserId(), "SUPPORT_UPDATE", Map.of("message", "Support replied on ticket " + t.getTicketRef()),
                "Support ticket", "Support replied on ticket " + t.getTicketRef());
        return m;
    }

    @Transactional
    public SupportTicket assign(Long ticketId, Long assigneeId, Long actorId, String reason) {
        SupportTicket t = get(ticketId);
        var assignee = users.findById(assigneeId).orElseThrow(() -> ApiException.notFound("Staff user"));
        if (!assignee.hasRole(Role.SUPER_ADMIN) && !assignee.hasRole(Role.SUPPORT_ADMIN)) {
            throw ApiException.badRequest("NOT_SUPPORT_STAFF", "Tickets can be assigned only to Support or Super Admins");
        }
        Long old = t.getAssignedTo();
        t.setAssignedTo(assigneeId);
        t.setUpdatedAt(Instant.now());
        audit.record(actorId, "TICKET_ASSIGNED", "SUPPORT_TICKET", t.getId(), old, assigneeId, reason);
        return tickets.save(t);
    }

    @Transactional
    public SupportTicket changeStatus(Long ticketId, String status, String priority, Long actorId, String note) {
        SupportTicket t = get(ticketId);
        String oldDesc = t.getStatus() + "/" + t.getPriority();
        if (status != null) {
            String s = status.toUpperCase();
            if (!STATUSES.contains(s)) throw ApiException.badRequest("INVALID_STATUS", "Unknown status");
            t.setStatus(s);
            if (("RESOLVED".equals(s) || "CLOSED".equals(s)) && t.getResolvedAt() == null) t.setResolvedAt(Instant.now());
            if ("OPEN".equals(s) || "IN_PROGRESS".equals(s)) t.setResolvedAt(null);
        }
        if (priority != null) {
            String p = priority.toUpperCase();
            if (!PRIORITIES.contains(p)) throw ApiException.badRequest("INVALID_PRIORITY", "Unknown priority");
            t.setPriority(p);
        }
        t.setUpdatedAt(Instant.now());
        if (note != null && !note.isBlank()) addMessage(t, actorId, true, note.trim());
        audit.record(actorId, "TICKET_STATUS_CHANGED", "SUPPORT_TICKET", t.getId(), oldDesc, t.getStatus() + "/" + t.getPriority(), note);
        notifications.notify(t.getUserId(), "SUPPORT_UPDATE",
                Map.of("message", "Ticket " + t.getTicketRef() + " is now " + t.getStatus().replace('_', ' ').toLowerCase()),
                "Support ticket", "Ticket " + t.getTicketRef() + " updated");
        return tickets.save(t);
    }

    private TicketMessage addMessage(SupportTicket t, Long sender, boolean staff, String text) {
        if (text == null || text.isBlank()) throw ApiException.badRequest("MESSAGE_REQUIRED", "Message is required");
        TicketMessage m = new TicketMessage();
        m.setTicketId(t.getId());
        m.setSenderUserId(sender);
        m.setFromStaff(staff);
        m.setMessage(text.length() > 4000 ? text.substring(0, 4000) : text);
        tickets.save(t);
        return messages.save(m);
    }
}
