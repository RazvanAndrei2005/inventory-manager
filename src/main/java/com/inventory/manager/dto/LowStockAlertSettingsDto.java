package com.inventory.manager.dto;

import com.inventory.manager.entity.EmailRecipientScope;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Public-safe view of low-stock alert settings. Raw webhook URLs and mail API keys
 * are intentionally excluded so secret tokens are never exposed to clients.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LowStockAlertSettingsDto {
    private boolean enabled;
    private int threshold;
    private String maskedWebhookUrl;
    private boolean webhookConfigured;
    private boolean emailEnabled;
    private EmailRecipientScope emailScope;
    private boolean emailProviderConfigured;
    private String emailProvider;
    private int activeRecipientCount;
    private Instant updatedAt;
}
