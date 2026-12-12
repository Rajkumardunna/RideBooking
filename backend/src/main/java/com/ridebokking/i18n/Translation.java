package com.ridebokking.i18n;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One text in one language. "value" is the published text (shown to users when published=true).
 * "draftValue" is an edit waiting for the Publish action.
 */
@Entity
@Table(name = "translations")
@Getter @Setter @NoArgsConstructor
public class Translation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String languageCode;
    private String msgKey;
    private String value;
    private String draftValue;
    private boolean published;
    private Long updatedBy;
    private Instant updatedAt = Instant.now();
}
