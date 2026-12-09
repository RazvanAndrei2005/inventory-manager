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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LowStockAlertServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void recordAndDeliver_marksSent_whenWebhookReturns2xx() throws Exception {
        LowStockAlertRepository alertRepo = mock(LowStockAlertRepository.class);
        LowStockAlertSettingsRepository settingsRepo = mock(LowStockAlertSettingsRepository.class);
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        when(settingsRepo.findById(LowStockAlertSettings.SINGLETON_ID)).thenReturn(Optional.of(
                new LowStockAlertSettings(1L, true, 5, "https://hooks.example.com/alerts", Instant.now())
        ));
        when(response.statusCode()).thenReturn(204);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        when(alertRepo.save(any(LowStockAlert.class))).thenAnswer(inv -> {
            LowStockAlert a = inv.getArgument(0);
            a.setId(42L);
            return a;
        });

        LowStockEmailService emailService = mock(LowStockEmailService.class);
        when(emailService.sendLowStockEmail(any(), any()))
                .thenReturn(new EmailDeliveryResult(EmailDeliveryStatus.SENT, 3, null));

        LowStockAlertService service = new LowStockAlertService(
                alertRepo, settingsRepo, emailService, objectMapper, httpClient, "");
        LowStockAlertResponseDto result = service.recordAndDeliver(
                new LowStockDetectedEvent(10L, "Keyboard", "SKU-KB", 8, 4, 5, "SALE", "Order #100")
        );

        assertThat(result.getId()).isEqualTo(42L);
        assertThat(result.getDeliveryStatus()).isEqualTo(AlertDeliveryStatus.SENT);
        assertThat(result.getHttpStatus()).isEqualTo(204);
        assertThat(result.getErrorMessage()).isNull();
        assertThat(result.getEmailStatus()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(result.getEmailRecipientCount()).isEqualTo(3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordAndDeliver_marksFailed_whenWebhookReturnsErrorStatus() throws Exception {
        LowStockAlertRepository alertRepo = mock(LowStockAlertRepository.class);
        LowStockAlertSettingsRepository settingsRepo = mock(LowStockAlertSettingsRepository.class);
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        when(settingsRepo.findById(LowStockAlertSettings.SINGLETON_ID)).thenReturn(Optional.of(
                new LowStockAlertSettings(1L, true, 5, "https://hooks.example.com/secret-token-xyz", Instant.now())
        ));
        when(response.statusCode()).thenReturn(502);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        when(alertRepo.save(any(LowStockAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        LowStockEmailService emailService = mock(LowStockEmailService.class);
        when(emailService.sendLowStockEmail(any(), any()))
                .thenReturn(new EmailDeliveryResult(EmailDeliveryStatus.SKIPPED, 0, null));

        LowStockAlertService service = new LowStockAlertService(
                alertRepo, settingsRepo, emailService, objectMapper, httpClient, "");
        LowStockAlertResponseDto result = service.recordAndDeliver(
                new LowStockDetectedEvent(10L, "Keyboard", "SKU-KB", 6, 5, 5, "ADJUSTMENT", "Damaged")
        );

        assertThat(result.getDeliveryStatus()).isEqualTo(AlertDeliveryStatus.FAILED);
        assertThat(result.getHttpStatus()).isEqualTo(502);
        assertThat(result.getErrorMessage()).contains("502").doesNotContain("secret-token-xyz");
    }

    @Test
    void recordAndDeliver_logsLocallyWithoutHttpCall_whenNoWebhookConfigured() throws Exception {
        LowStockAlertRepository alertRepo = mock(LowStockAlertRepository.class);
        LowStockAlertSettingsRepository settingsRepo = mock(LowStockAlertSettingsRepository.class);
        HttpClient httpClient = mock(HttpClient.class);

        when(settingsRepo.findById(LowStockAlertSettings.SINGLETON_ID)).thenReturn(Optional.of(
                new LowStockAlertSettings(1L, true, 5, null, Instant.now())
        ));
        when(alertRepo.save(any(LowStockAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        LowStockEmailService emailService = mock(LowStockEmailService.class);
        when(emailService.sendLowStockEmail(any(), any()))
                .thenReturn(new EmailDeliveryResult(EmailDeliveryStatus.SKIPPED, 0, null));

        LowStockAlertService service = new LowStockAlertService(
                alertRepo, settingsRepo, emailService, objectMapper, httpClient, "");
        LowStockAlertResponseDto result = service.recordAndDeliver(
                new LowStockDetectedEvent(10L, "Mouse", "SKU-MS", 7, 3, 5, "SALE", "Order #101")
        );

        assertThat(result.getDeliveryStatus()).isEqualTo(AlertDeliveryStatus.LOGGED);
        assertThat(result.getHttpStatus()).isNull();
        verify(httpClient, never()).send(any(), any());
    }

    @Test
    void updateSettings_masksWebhookSecretPreservesExistingOnBlankAndClearsExplicitly() {
        LowStockAlertRepository alertRepo = mock(LowStockAlertRepository.class);
        LowStockAlertSettingsRepository settingsRepo = mock(LowStockAlertSettingsRepository.class);
        LowStockEmailService emailService = mock(LowStockEmailService.class);
        when(emailService.activeProviderName()).thenReturn("BREVO");
        when(emailService.resolveRecipientEmails(any())).thenReturn(List.of("u1@gmail.com", "u2@gmail.com"));

        LowStockAlertService service = new LowStockAlertService(
                alertRepo, settingsRepo, emailService, objectMapper, mock(HttpClient.class), "");

        assertThatThrownBy(() -> service.updateSettings(
                new LowStockAlertSettingsUpdateDto(true, 5, "ftp://example.com/hook")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("http or https");

        assertThatThrownBy(() -> service.updateSettings(
                new LowStockAlertSettingsUpdateDto(true, 5, "http://169.254.169.254/latest/meta-data")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not permitted");

        LowStockAlertSettings persisted = new LowStockAlertSettings();
        when(settingsRepo.findById(LowStockAlertSettings.SINGLETON_ID)).thenReturn(Optional.of(persisted));
        when(settingsRepo.save(any(LowStockAlertSettings.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1) Save webhook with secret token -> DTO masks token and never exposes raw URL
        LowStockAlertSettingsDto updated = service.updateSettings(
                new LowStockAlertSettingsUpdateDto(true, 8, "  https://discord.com/api/webhooks/12345/SUPER_SECRET_TOKEN_9876  "));
        assertThat(updated.getThreshold()).isEqualTo(8);
        assertThat(updated.isWebhookConfigured()).isTrue();
        assertThat(updated.getMaskedWebhookUrl()).isEqualTo("https://discord.com/••••9876");
        assertThat(updated.getMaskedWebhookUrl()).doesNotContain("SUPER_SECRET_TOKEN");
        assertThat(updated.getEmailProvider()).isEqualTo("BREVO");

        // 2) Updating threshold with blank webhookUrl preserves existing saved webhook
        LowStockAlertSettingsDto preserved = service.updateSettings(
                new LowStockAlertSettingsUpdateDto(true, 10, "", false, true, EmailRecipientScope.STAFF));
        assertThat(preserved.isWebhookConfigured()).isTrue();
        assertThat(persisted.getWebhookUrl()).contains("SUPER_SECRET_TOKEN_9876");

        // 3) Explicit clearWebhook=true wipes saved webhook
        LowStockAlertSettingsDto cleared = service.updateSettings(
                new LowStockAlertSettingsUpdateDto(true, 10, null, true, true, EmailRecipientScope.STAFF));
        assertThat(cleared.isWebhookConfigured()).isFalse();
        assertThat(cleared.getMaskedWebhookUrl()).isNull();
        assertThat(persisted.getWebhookUrl()).isNull();

        ArgumentCaptor<LowStockAlertSettings> captor = ArgumentCaptor.forClass(LowStockAlertSettings.class);
        verify(settingsRepo, org.mockito.Mockito.times(3)).save(captor.capture());
    }
}
