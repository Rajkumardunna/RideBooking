package com.ridebokking.support;

import com.ridebokking.geo.AdminScope;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.support.SupportEntities.SupportTicket;
import com.ridebokking.support.SupportEntities.TicketMessage;
import com.ridebokking.support.SupportRepositories.SupportTicketRepository;
import com.ridebokking.support.SupportService.TicketView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Support tickets: user side (/api/support) and staff side (/api/admin/support). */
@RestController
public class SupportController {

    private final SupportService service;
    private final SupportTicketRepository tickets;
    private final AdminScope scope;

    public SupportController(SupportService service, SupportTicketRepository tickets, AdminScope scope) {
        this.service = service;
        this.tickets = tickets;
        this.scope = scope;
    }

    public record CreateTicket(@NotBlank String category, @NotBlank @Size(max = 150) String subject,
                               @NotBlank @Size(max = 4000) String description, String priority,
                               @Size(max = 30) String relatedType, Long relatedId, String asRole) {}
    public record MessageRequest(@NotBlank @Size(max = 4000) String message) {}
    public record AssignRequest(Long assigneeId, String reason) {}
    public record StatusRequest(String status, String priority, @Size(max = 4000) String note) {}

    // ---------- User ----------

    @PostMapping("/api/support/tickets")
    public SupportTicket create(@Valid @RequestBody CreateTicket r) {
        return service.create(CurrentUser.require(), r.asRole(), r.category(), r.subject(), r.description(), r.priority(),
                r.relatedType(), r.relatedId());
    }

    @GetMapping("/api/support/tickets")
    public Page<SupportTicket> mine(@RequestParam(defaultValue = "0") int page) {
        return tickets.findByUserIdOrderByCreatedAtDesc(CurrentUser.id(), PageRequest.of(page, 30));
    }

    @GetMapping("/api/support/tickets/{id}")
    public TicketView get(@PathVariable Long id) {
        return service.view(service.own(id, CurrentUser.id()));
    }

    @PostMapping("/api/support/tickets/{id}/messages")
    public TicketMessage reply(@PathVariable Long id, @Valid @RequestBody MessageRequest r) {
        return service.userReply(id, CurrentUser.id(), r.message());
    }

    @PostMapping("/api/support/tickets/{id}/close")
    public SupportTicket close(@PathVariable Long id) {
        return service.userClose(id, CurrentUser.id());
    }

    // ---------- Support staff ----------

    @GetMapping("/api/admin/support/tickets")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Page<SupportTicket> search(@RequestParam(required = false) String status, @RequestParam(required = false) String category,
                                      @RequestParam(required = false) Boolean mine, @RequestParam(defaultValue = "0") int page) {
        return tickets.search(blank(status), blank(category), Boolean.TRUE.equals(mine) ? CurrentUser.id() : null,
                !scope.isCityLimited(), scope.queryCities(), PageRequest.of(page, 50));
    }

    @GetMapping("/api/admin/support/tickets/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public TicketView adminGet(@PathVariable Long id) {
        checkTicket(id);
        return service.view(service.get(id));
    }

    @PostMapping("/api/admin/support/tickets/{id}/reply")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public TicketMessage staffReply(@PathVariable Long id, @Valid @RequestBody MessageRequest r) {
        checkTicket(id);
        return service.staffReply(id, CurrentUser.id(), r.message());
    }

    @PostMapping("/api/admin/support/tickets/{id}/assign")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public SupportTicket assign(@PathVariable Long id, @RequestBody AssignRequest r) {
        checkTicket(id);
        Long assignee = r.assigneeId() == null ? CurrentUser.id() : r.assigneeId();
        return service.assign(id, assignee, CurrentUser.id(), r.reason());
    }

    @PostMapping("/api/admin/support/tickets/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public SupportTicket status(@PathVariable Long id, @Valid @RequestBody StatusRequest r) {
        checkTicket(id);
        return service.changeStatus(id, r.status(), r.priority(), CurrentUser.id(), r.note());
    }

    /** City-limited Support Admin: only tickets of people in their cities. */
    private void checkTicket(Long id) {
        if (scope.isCityLimited()) scope.checkUser(service.get(id).getUserId());
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.toUpperCase(); }
}
