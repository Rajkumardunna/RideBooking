package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "layout_seats")
@Getter @Setter @NoArgsConstructor
public class LayoutSeat {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long layoutId;
    private String seatNumber;
    private String deck = "LOWER";
    private int rowNo;
    private int colNo;
    private String seatType;
    private String position;
    private boolean ladiesOnly;
}
