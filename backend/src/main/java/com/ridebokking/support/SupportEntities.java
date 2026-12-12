package com.ridebokking.support;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Support, safety and chatbot tables (see V4__support_i18n.sql).
 * Each nested entity has an explicit @Entity name: without it Hibernate names them
 * "SupportEntities$SosIncident" and JPQL like "select s from SosIncident s" fails.
 */
public final class SupportEntities {
    private SupportEntities() {}

    @Entity(name = "SupportTicket")
    @Table(name = "support_tickets")
    @Getter @Setter @NoArgsConstructor
    public static class SupportTicket {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private String ticketRef;
        private Long userId;
        private String requesterRole;
        private String category;
        private String subject;
        private String description;
        private String status = "OPEN";
        private String priority = "NORMAL";
        private String relatedType;
        private Long relatedId;
        private Long assignedTo;
        private Instant createdAt = Instant.now();
        private Instant updatedAt = Instant.now();
        private Instant resolvedAt;
    }

    @Entity(name = "TicketMessage")
    @Table(name = "ticket_messages")
    @Getter @Setter @NoArgsConstructor
    public static class TicketMessage {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private Long ticketId;
        private Long senderUserId;
        private boolean fromStaff;
        private String message;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "TrustedContact")
    @Table(name = "trusted_contacts")
    @Getter @Setter @NoArgsConstructor
    public static class TrustedContact {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private Long userId;
        private String name;
        private String phone;
        private String relation;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "SosIncident")
    @Table(name = "sos_incidents")
    @Getter @Setter @NoArgsConstructor
    public static class SosIncident {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private String incidentRef;
        private Long userId;
        private String rideType;
        private Long rideId;
        private BigDecimal latitude;
        private BigDecimal longitude;
        private String message;
        private String status = "OPEN";
        private Instant lastLocationAt = Instant.now();
        private Long acknowledgedBy;
        private Instant acknowledgedAt;
        private Long resolvedBy;
        private Instant resolvedAt;
        private String resolutionNote;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "SosContactAlert")
    @Table(name = "sos_contact_alerts")
    @Getter @Setter @NoArgsConstructor
    public static class SosContactAlert {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private Long incidentId;
        private String contactName;
        private String contactPhone;
        private String channel;
        private String provider;
        private String status;
        private String failureReason;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "UserBlock")
    @Table(name = "user_blocks")
    @Getter @Setter @NoArgsConstructor
    public static class UserBlock {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private Long blockerId;
        private Long blockedId;
        private String reason;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "UserReport")
    @Table(name = "user_reports")
    @Getter @Setter @NoArgsConstructor
    public static class UserReport {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private Long reporterId;
        private Long reportedId;
        private String rideType;
        private Long rideId;
        private String reason;
        private String details;
        private String status = "OPEN";
        private Long reviewedBy;
        private String reviewNote;
        private Instant reviewedAt;
        private Instant createdAt = Instant.now();
    }

    @Entity(name = "ChatbotIntent")
    @Table(name = "chatbot_intents")
    @Getter @Setter @NoArgsConstructor
    public static class ChatbotIntent {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;
        private String role;
        private String topic;
        private String languageCode;
        private String keywords;
        private String answer;
        private boolean active = true;
        private int sortOrder = 100;
        private Long updatedBy;
        private Instant updatedAt = Instant.now();
    }
}
