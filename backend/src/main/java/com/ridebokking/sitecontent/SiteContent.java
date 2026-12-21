package com.ridebokking.sitecontent;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One website text changed by Super Admin, in one language. Texts without a row show the website's built-in default. */
@Entity
@Table(name = "site_content")
@Getter @Setter @NoArgsConstructor
public class SiteContent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "content_key")
    private String key;
    private String lang;
    private String body;
    private Long updatedBy;
    private Instant updatedAt = Instant.now();
}
