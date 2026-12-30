package com.ridebokking.launch;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin > Launch offer: spots taken and who has them. The settings themselves are changed through /api/admin/settings. */
@RestController
public class LaunchAdminController {

    private final LaunchOffers offers;

    public LaunchAdminController(LaunchOffers offers) { this.offers = offers; }

    @GetMapping("/api/admin/launch-offer")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public LaunchOffers.Status status() { return offers.status(); }
}
