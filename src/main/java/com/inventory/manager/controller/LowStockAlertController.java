package com.inventory.manager.controller;

import com.inventory.manager.dto.LowStockAlertResponseDto;
import com.inventory.manager.dto.LowStockAlertSettingsDto;
import com.inventory.manager.dto.LowStockAlertSettingsUpdateDto;
import com.inventory.manager.service.LowStockAlertService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts")
public class LowStockAlertController {

    private final LowStockAlertService lowStockAlertService;

    public LowStockAlertController(LowStockAlertService lowStockAlertService) {
        this.lowStockAlertService = lowStockAlertService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Page<LowStockAlertResponseDto>> getAlerts(
            @ParameterObject @PageableDefault(page = 0, size = 15) Pageable pageable) {
        return ResponseEntity.ok(lowStockAlertService.getAlerts(pageable));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<LowStockAlertSettingsDto> getSettings() {
        return ResponseEntity.ok(lowStockAlertService.getSettings());
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LowStockAlertSettingsDto> updateSettings(
            @Valid @RequestBody LowStockAlertSettingsUpdateDto request) {
        return ResponseEntity.ok(lowStockAlertService.updateSettings(request));
    }

    @PostMapping("/test")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<LowStockAlertResponseDto> sendTestAlert() {
        return ResponseEntity.ok(lowStockAlertService.sendTestAlert());
    }
}
