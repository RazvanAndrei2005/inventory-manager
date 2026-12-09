package com.inventory.manager.service;

import com.inventory.manager.dto.LowStockAlertResponseDto;
import com.inventory.manager.dto.LowStockAlertSettingsDto;
import com.inventory.manager.dto.LowStockAlertSettingsUpdateDto;
import com.inventory.manager.entity.AlertDeliveryStatus;
import com.inventory.manager.entity.EmailDeliveryStatus;
import com.inventory.manager.entity.EmailRecipientScope;
import com.inventory.manager.entity.LowStockAlert;
import com.inventory.manager.entity.LowStockAlertSettings;
import com.inventory.manager.event.LowStockDetectedEvent;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.repository.LowStockAlertRepository;
import com.inventory.manager.repository.LowStockAlertSettingsRepository;
import com.inventory.manager.service.LowStockEmailService.EmailDeliveryResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
public class LowStockAlertService {

    private static final Duration WEBHOOK_TIMEOUT = Duration.ofSeconds(5);

    private final LowStockAlertRepository alertRepository;
    private final LowStockAlertSettingsRepository settingsRepository;
    private final LowStockEmailService emailService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String defaultWebhookUrl;

    @Autowired
    public LowStockAlertService(
            LowStockAlertRepository alertRepository,
            LowStockAlertSettingsRepository settingsRepository,
            LowStockEmailService emailService,
            ObjectMapper objectMapper,
            @Value("${app.alerts.webhook-url:}") String defaultWebhookUrl) {
        this(
                alertRepository,
                settingsRepository,
                emailService,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(WEBHOOK_TIMEOUT).build(),
                defaultWebhookUrl
        );
    }

    LowStockAlertService(
            LowStockAlertRepository alertRepository,
            LowStockAlertSettingsRepository settingsRepository,
            LowStockEmailService emailService,
            ObjectMapper objectMapper,
            HttpClient httpClient,
            String defaultWebhookUrl) {
        this.alertRepository = alertRepository;
        this.settingsRepository = settingsRepository;
        this.emailService = emailService;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.defaultWebhookUrl = defaultWebhookUrl != null ? defaultWebhookUrl.trim() : "";
    }

    @Transactional(readOnly = true)
    public Page<LowStockAlertResponseDto> getAlerts(Pageable pageable) {
        return alertRepository.findAllByOrderByCreatedAtDesc(pageable).map(this::mapToDto);
    }

    @Transactional(readOnly = true)
    public LowStockAlertSettingsDto getSettings() {
        LowStockAlertSettings settings = loadSettingsOrDefault();
        String effectiveUrl = resolveWebhookUrl(settings);
        return toSettingsDto(settings, effectiveUrl);
    }

    @Transactional
    public LowStockAlertSettingsDto updateSettings(LowStockAlertSettingsUpdateDto request) {
        LowStockAlertSettings settings = loadSettingsOrDefault();
        settings.setId(LowStockAlertSettings.SINGLETON_ID);
        settings.setEnabled(request.isEnabled());
        settings.setThreshold(request.getThreshold());

        if (request.isClearWebhook()) {
            settings.setWebhookUrl(null);
        } else if (request.getWebhookUrl() != null && !request.getWebhookUrl().isBlank()) {
            settings.setWebhookUrl(normalizeAndValidateWebhookUrl(request.getWebhookUrl()));
        }

        settings.setEmailEnabled(request.isEmailEnabled());
        settings.setEmailScope(request.getEmailScope() != null ? request.getEmailScope() : EmailRecipientScope.ALL_USERS);
        settings.setUpdatedAt(Instant.now());
        LowStockAlertSettings saved = settingsRepository.save(settings);
        return toSettingsDto(saved, resolveWebhookUrl(saved));
    }

    public LowStockAlertResponseDto sendTestAlert() {
        LowStockAlertSettings settings = loadSettingsOrDefault();
        LowStockDetectedEvent testEvent = new LowStockDetectedEvent(
                null,
                "Test Product",
                "SKU-ALERT-TEST",
                settings.getThreshold() + 3,
                Math.max(0, settings.getThreshold()),
                settings.getThreshold(),
                "TEST",
                "Manual test alert"
        );
        return recordAndDeliver(testEvent);
    }

    public LowStockAlertResponseDto recordAndDeliver(LowStockDetectedEvent event) {
        LowStockAlertSettings settings = loadSettingsOrDefault();
        String webhookUrl = resolveWebhookUrl(settings);

        LowStockAlert alert = new LowStockAlert();
        alert.setProductId(event.productId());
        alert.setProductName(event.productName());
        alert.setProductSku(event.productSku());
        alert.setPreviousQuantity(event.previousQuantity());
        alert.setCurrentQuantity(event.currentQuantity());
        alert.setThreshold(event.threshold());
        alert.setTriggerType(event.triggerType());
        alert.setReason(event.reason());
        alert.setDeliveryStatus(AlertDeliveryStatus.LOGGED);

        if (webhookUrl != null && !webhookUrl.isBlank()) {
            deliverWebhook(alert, webhookUrl);
        }

        if (settings.isEmailEnabled() && emailService != null) {
            EmailDeliveryResult emailResult = emailService.sendLowStockEmail(alert, settings.getEmailScope());
            alert.setEmailStatus(emailResult.status());
            alert.setEmailRecipientCount(emailResult.recipientCount());
            alert.setEmailErrorMessage(emailResult.errorMessage());
        } else {
            alert.setEmailStatus(EmailDeliveryStatus.SKIPPED);
            alert.setEmailRecipientCount(0);
        }

        LowStockAlert saved = alertRepository.save(alert);
        return mapToDto(saved);
    }

    private void deliverWebhook(LowStockAlert alert, String webhookUrl) {
        URI targetUri = URI.create(webhookUrl);
        try {
            String summaryText = String.format(
                    "[Low Stock Alert] %s (%s) dropped from %d to %d units (threshold: %d, trigger: %s)",
                    alert.getProductName(),
                    alert.getProductSku(),
                    alert.getPreviousQuantity(),
                    alert.getCurrentQuantity(),
                    alert.getThreshold(),
                    alert.getTriggerType()
            );

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("event", "LOW_STOCK_DETECTED");
            payload.put("text", summaryText);
            payload.put("content", summaryText);
            payload.put("productId", alert.getProductId());
            payload.put("productName", alert.getProductName());
            payload.put("productSku", alert.getProductSku());
            payload.put("previousQuantity", alert.getPreviousQuantity());
            payload.put("currentQuantity", alert.getCurrentQuantity());
            payload.put("threshold", alert.getThreshold());
            payload.put("triggerType", alert.getTriggerType());
            payload.put("reason", alert.getReason());
            payload.put("timestamp", Instant.now().toString());

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(targetUri)
                    .timeout(WEBHOOK_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "InventoryManager-Alerts/1.0")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();
            alert.setHttpStatus(statusCode);
            if (statusCode >= 200 && statusCode < 300) {
                alert.setDeliveryStatus(AlertDeliveryStatus.SENT);
            } else {
                alert.setDeliveryStatus(AlertDeliveryStatus.FAILED);
                alert.setErrorMessage("Webhook endpoint returned HTTP " + statusCode);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            alert.setDeliveryStatus(AlertDeliveryStatus.FAILED);
            alert.setErrorMessage("Webhook delivery interrupted");
        } catch (Exception ex) {
            // Never log the full webhook URL path because Discord/Slack embed secret tokens in the path
            log.warn("Low-stock webhook delivery failed for product={} (host={}, errorType={})",
                    alert.getProductSku(), targetUri.getHost(), ex.getClass().getSimpleName());
            alert.setDeliveryStatus(AlertDeliveryStatus.FAILED);
            alert.setErrorMessage("Webhook request failed (connection or timeout error)");
        }
    }

    private LowStockAlertSettings loadSettingsOrDefault() {
        return settingsRepository.findById(LowStockAlertSettings.SINGLETON_ID)
                .orElseGet(() -> {
                    LowStockAlertSettings s = new LowStockAlertSettings();
                    s.setId(LowStockAlertSettings.SINGLETON_ID);
                    s.setEnabled(true);
                    s.setThreshold(LowStockAlertSettings.DEFAULT_THRESHOLD);
                    s.setUpdatedAt(Instant.now());
                    return s;
                });
    }

    private String resolveWebhookUrl(LowStockAlertSettings settings) {
        if (settings.getWebhookUrl() != null && !settings.getWebhookUrl().isBlank()) {
            return settings.getWebhookUrl().trim();
        }
        return defaultWebhookUrl.isBlank() ? null : defaultWebhookUrl;
    }

    static String maskWebhookUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme() != null ? uri.getScheme() : "https";
            String host = uri.getHost() != null ? uri.getHost() : "webhook";
            String path = uri.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                return scheme + "://" + host + "/••••";
            }
            String tail = path.length() >= 4 ? path.substring(path.length() - 4) : "";
            return scheme + "://" + host + "/••••" + tail;
        } catch (IllegalArgumentException ex) {
            return "••••";
        }
    }

    static String normalizeAndValidateWebhookUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Invalid webhook URL format");
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new BadRequestException("Webhook URL must use http or https");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("Webhook URL must include a valid host");
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if ("169.254.169.254".equals(lowerHost) || "metadata.google.internal".equals(lowerHost)) {
            throw new BadRequestException("Webhook URL host is not permitted");
        }
        return trimmed;
    }

    private LowStockAlertSettingsDto toSettingsDto(LowStockAlertSettings settings, String effectiveUrl) {
        EmailRecipientScope scope = settings.getEmailScope() != null
                ? settings.getEmailScope()
                : EmailRecipientScope.ALL_USERS;
        String provider = emailService != null ? emailService.activeProviderName() : "NONE";
        boolean providerConfigured = !"NONE".equals(provider);
        int recipientCount = emailService != null ? emailService.resolveRecipientEmails(scope).size() : 0;
        return new LowStockAlertSettingsDto(
                settings.isEnabled(),
                settings.getThreshold(),
                maskWebhookUrl(effectiveUrl),
                effectiveUrl != null && !effectiveUrl.isBlank(),
                settings.isEmailEnabled(),
                scope,
                providerConfigured,
                provider,
                recipientCount,
                settings.getUpdatedAt()
        );
    }

    private LowStockAlertResponseDto mapToDto(LowStockAlert alert) {
        return new LowStockAlertResponseDto(
                alert.getId(),
                alert.getProductId(),
                alert.getProductName(),
                alert.getProductSku(),
                alert.getPreviousQuantity(),
                alert.getCurrentQuantity(),
                alert.getThreshold(),
                alert.getTriggerType(),
                alert.getReason(),
                alert.getDeliveryStatus(),
                alert.getHttpStatus(),
                alert.getErrorMessage(),
                alert.getEmailStatus(),
                alert.getEmailRecipientCount(),
                alert.getEmailErrorMessage(),
                alert.getCreatedAt()
        );
    }
}
