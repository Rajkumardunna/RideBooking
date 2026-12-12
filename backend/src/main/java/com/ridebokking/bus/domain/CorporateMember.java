package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "corporate_members")
@Getter @Setter @NoArgsConstructor
public class CorporateMember {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long accountId;
    private Long userId;
    private String memberRole = "EMPLOYEE";
    private boolean active = true;
}
