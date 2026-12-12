package com.ridebokking.i18n;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "languages")
@Getter @Setter @NoArgsConstructor
public class Language {
    @Id
    private String code;
    private String name;
    private String nativeName;
    private boolean enabled;
    @com.fasterxml.jackson.annotation.JsonProperty("isDefault")
    private boolean isDefault;
    private int sortOrder;
}
