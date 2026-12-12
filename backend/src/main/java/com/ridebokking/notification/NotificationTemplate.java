package com.ridebokking.notification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notification_templates")
@Getter @Setter @NoArgsConstructor
public class NotificationTemplate {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String code;
    private String channel;
    private String languageCode;
    private String title;
    private String body;
    private boolean active = true;
}
