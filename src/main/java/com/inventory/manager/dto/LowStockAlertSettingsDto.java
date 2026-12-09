package com.inventory.manager.dto;

import com.inventory.manager.entity.EmailRecipientScope;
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
    private boolean emailEnabled;
    private EmailRecipientScope emailScope;
    private boolean emailProviderConfigured;
    private int activeRecipientCount;
    private Instant updatedAt;

    public LowStockAlertSettingsDto(boolean enabled, int threshold, String webhookUrl,
                                      boolean webhookConfigured, Instant updatedAt) {
        this(enabled, threshold, webhookUrl, webhookConfigured, true, EmailRecipientScope.ALL_USERS, false, 0, updatedAt);
    }
}
