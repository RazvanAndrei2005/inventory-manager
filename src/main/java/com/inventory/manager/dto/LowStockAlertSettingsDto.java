package com.inventory.manager.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LowStockAlertSettingsDto {
    private boolean enabled;
    private int threshold;
    private String webhookUrl;
    private boolean webhookConfigured;
    private Instant updatedAt;
}
