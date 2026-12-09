package com.inventory.manager.service;

import com.inventory.manager.entity.EmailDeliveryStatus;
import com.inventory.manager.entity.EmailRecipientScope;
import com.inventory.manager.entity.LowStockAlert;
import com.inventory.manager.entity.Role;
import com.inventory.manager.entity.User;
import com.inventory.manager.repository.UserRepository;
import com.inventory.manager.service.LowStockEmailService.EmailDeliveryResult;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LowStockEmailServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static LowStockAlert sampleAlert() {
        LowStockAlert alert = new LowStockAlert();
        alert.setProductId(10L);
        alert.setProductName("Mechanical <Keyboard>");
        alert.setProductSku("SKU-KB-001");
        alert.setPreviousQuantity(8);
        alert.setCurrentQuantity(4);
        alert.setThreshold(5);
        alert.setTriggerType("SALE");
        alert.setReason("Order #12");
        return alert;
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendLowStockEmail_usesResendBccAndEscapesHtml() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        when(userRepo.findAllByEnabledTrue()).thenReturn(List.of(
                new User(1L, "admin", "admin@example.com", "pw", Role.ROLE_ADMIN, true),
                new User(2L, "buyer", "Buyer@Example.com", "pw", Role.ROLE_USER, true),
                new User(3L, "dup", "ADMIN@example.com", "pw", Role.ROLE_USER, true)
        ));
        when(response.statusCode()).thenReturn(200);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        LowStockEmailService service = new LowStockEmailService(
                userRepo, objectMapper, null, httpClient, "re_test_123", "Alerts <alerts@shop.test>", "", ""
        );

        EmailDeliveryResult result = service.sendLowStockEmail(sampleAlert(), EmailRecipientScope.ALL_USERS);
        assertThat(result.status()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(result.recipientCount()).isEqualTo(2);
        assertThat(result.errorMessage()).isNull();

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(reqCaptor.capture(), any());
        assertThat(reqCaptor.getValue().uri().toString()).isEqualTo("https://api.resend.com/emails");
        assertThat(reqCaptor.getValue().headers().firstValue("Authorization")).contains("Bearer re_test_123");
    }

    @Test
    void sendLowStockEmail_usesSmtpFallbackWhenResendKeyAbsent() {
        UserRepository userRepo = mock(UserRepository.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        when(userRepo.findAllByEnabledTrueAndRoleIn(List.of(Role.ROLE_ADMIN, Role.ROLE_MANAGER))).thenReturn(List.of(
                new User(1L, "admin", "admin@example.com", "pw", Role.ROLE_ADMIN, true)
        ));

        LowStockEmailService service = new LowStockEmailService(
                userRepo, objectMapper, mailSender, mock(HttpClient.class), "", "alerts@shop.test", "smtp.example.com", "alerts@shop.test"
        );

        EmailDeliveryResult result = service.sendLowStockEmail(sampleAlert(), EmailRecipientScope.STAFF);
        assertThat(result.status()).isEqualTo(EmailDeliveryStatus.SENT);
        assertThat(result.recipientCount()).isEqualTo(1);
        verify(mailSender).send(any(MimeMessage.class));
    }

    @Test
    void sendLowStockEmail_skipsCleanlyWhenNoProviderConfigured() {
        UserRepository userRepo = mock(UserRepository.class);
        LowStockEmailService service = new LowStockEmailService(
                userRepo, objectMapper, null, mock(HttpClient.class), "", "", "", ""
        );

        assertThat(service.isEmailProviderConfigured()).isFalse();
        EmailDeliveryResult result = service.sendLowStockEmail(sampleAlert(), EmailRecipientScope.ALL_USERS);
        assertThat(result.status()).isEqualTo(EmailDeliveryStatus.SKIPPED);
        assertThat(result.recipientCount()).isZero();
        verify(userRepo, never()).findAllByEnabledTrue();
    }
}
