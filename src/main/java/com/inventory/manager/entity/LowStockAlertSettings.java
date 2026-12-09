package com.inventory.manager.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "low_stock_alert_settings")
public class LowStockAlertSettings {

    public static final long SINGLETON_ID = 1L;
    public static final int DEFAULT_THRESHOLD = 5;

    @Id
    private Long id = SINGLETON_ID;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private int threshold = DEFAULT_THRESHOLD;

    @Column(name = "webhook_url", length = 512)
    private String webhookUrl;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_scope", nullable = false, length = 20)
    private EmailRecipientScope emailScope = EmailRecipientScope.ALL_USERS;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public LowStockAlertSettings(Long id, boolean enabled, int threshold, String webhookUrl, Instant updatedAt) {
        this(id, enabled, threshold, webhookUrl, true, EmailRecipientScope.ALL_USERS, updatedAt);
    }
}
