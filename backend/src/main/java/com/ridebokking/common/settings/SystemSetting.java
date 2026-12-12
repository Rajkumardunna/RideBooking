package com.ridebokking.common.settings;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "system_settings")
@Getter @Setter @NoArgsConstructor
public class SystemSetting {
    @Id
    @Column(name = "setting_key")
    private String key;
    private String value;
    private String valueType;
    private String category;
    private String description;
    private Long updatedBy;
    private Instant updatedAt = Instant.now();
}
