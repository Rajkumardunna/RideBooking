package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "route_stops")
@Getter @Setter @NoArgsConstructor
public class RouteStop {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long routeId;
    private Long cityId;
    private String name;
    private String address;
    private Double latitude;
    private Double longitude;
    private String stopType;
    private int minutesFromStart;
}
