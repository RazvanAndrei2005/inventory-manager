package com.inventory.manager.controller;

import com.inventory.manager.dto.AnalyticsSummaryDto;
import com.inventory.manager.security.CustomUserDetails;
import com.inventory.manager.service.AnalyticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'USER')")
    public ResponseEntity<AnalyticsSummaryDto> getSummary(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam(defaultValue = "14") int days,
            @RequestParam(required = false) String scope,
            @RequestParam(defaultValue = "UTC") String tz) {
        boolean isPrivileged = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_MANAGER"));
        return ResponseEntity.ok(analyticsService.getSummary(currentUser.getId(), isPrivileged, days, scope, tz));
    }
}
