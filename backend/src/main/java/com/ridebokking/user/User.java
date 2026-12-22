package com.ridebokking.user;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter @Setter @NoArgsConstructor
public class User {
    public static final String ACTIVE = "ACTIVE";
    public static final String SUSPENDED = "SUSPENDED";
    public static final String DELETED = "DELETED";
    /** Admin account switched off by a Super Admin (for example, the person left). Cannot sign in until activated. */
    public static final String DEACTIVATED = "DEACTIVATED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String phone;
    private String email;
    private String fullName;
    private String gender;
    private LocalDate dateOfBirth;
    /** When the date of birth was saved (null = before this was recorded). */
    private Instant dateOfBirthSetAt;
    @JsonIgnore
    private String passwordHash;
    private String status = ACTIVE;
    private String suspensionReason;
    private boolean phoneVerified;
    private String preferredLanguage = "en";
    private String themeMode = "SYSTEM";
    private String accentColor;
    private String referralCode;
    private Long referredBy;
    private boolean testAccount;
    private int failedLoginCount;
    private Instant loginLockedUntil;
    private boolean emailVerified;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    private Instant deletedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role")
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>(EnumSet.of(Role.CUSTOMER));

    public boolean hasRole(Role r) { return roles.contains(r); }

    public boolean isAdmin() {
        return roles.contains(Role.SUPER_ADMIN) || roles.contains(Role.CITY_ADMIN) || roles.contains(Role.SUPPORT_ADMIN);
    }
}
