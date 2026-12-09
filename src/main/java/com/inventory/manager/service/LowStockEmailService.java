package com.inventory.manager.service;

import com.inventory.manager.entity.EmailDeliveryStatus;
import com.inventory.manager.entity.EmailRecipientScope;
import com.inventory.manager.entity.LowStockAlert;
import com.inventory.manager.entity.Role;
import com.inventory.manager.entity.User;
import com.inventory.manager.repository.UserRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Delivers low-stock alert emails to enabled user accounts using either the
 * Resend HTTPS API (recommended for cloud containers that block SMTP ports) or
 * standard SMTP via {@link JavaMailSender}, with clean no-op skipping when
 * neither transport is configured.
 */
@Slf4j
@Service
public class LowStockEmailService {

    private static final String RESEND_ENDPOINT = "https://api.resend.com/emails";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(8);
    private static final int BCC_BATCH_SIZE = 50;
    private static final String DEFAULT_RESEND_FROM = "Inventory Manager <onboarding@resend.dev>";

    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final JavaMailSender mailSender;
    private final HttpClient httpClient;
    private final String resendApiKey;
    private final String mailFrom;
    private final String smtpHost;
    private final String smtpUsername;

    @Autowired
    public LowStockEmailService(
            UserRepository userRepository,
            ObjectMapper objectMapper,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.alerts.email.resend-api-key:}") String resendApiKey,
            @Value("${app.alerts.email.from:}") String mailFrom,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUsername) {
        this(
                userRepository,
                objectMapper,
                mailSenderProvider.getIfAvailable(),
                HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build(),
                resendApiKey,
                mailFrom,
                smtpHost,
                smtpUsername
        );
    }

    LowStockEmailService(
            UserRepository userRepository,
            ObjectMapper objectMapper,
            JavaMailSender mailSender,
            HttpClient httpClient,
            String resendApiKey,
            String mailFrom,
            String smtpHost,
            String smtpUsername) {
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.mailSender = mailSender;
        this.httpClient = httpClient;
        this.resendApiKey = trimToEmpty(resendApiKey);
        this.mailFrom = trimToEmpty(mailFrom);
        this.smtpHost = trimToEmpty(smtpHost);
        this.smtpUsername = trimToEmpty(smtpUsername);
    }

    public record EmailDeliveryResult(
            EmailDeliveryStatus status,
            int recipientCount,
            String errorMessage
    ) {
    }

    public boolean isEmailProviderConfigured() {
        return !resendApiKey.isEmpty() || (mailSender != null && !smtpHost.isEmpty());
    }

    public List<String> resolveRecipientEmails(EmailRecipientScope scope) {
        EmailRecipientScope effectiveScope = scope != null ? scope : EmailRecipientScope.ALL_USERS;
        List<User> users = effectiveScope == EmailRecipientScope.STAFF
                ? userRepository.findAllByEnabledTrueAndRoleIn(List.of(Role.ROLE_ADMIN, Role.ROLE_MANAGER))
                : userRepository.findAllByEnabledTrue();

        Map<String, String> deduplicated = new LinkedHashMap<>();
        for (User user : users) {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                String trimmed = user.getEmail().trim();
                deduplicated.putIfAbsent(trimmed.toLowerCase(Locale.ROOT), trimmed);
            }
        }
        return new ArrayList<>(deduplicated.values());
    }

    public EmailDeliveryResult sendLowStockEmail(LowStockAlert alert, EmailRecipientScope scope) {
        if (!isEmailProviderConfigured()) {
            return new EmailDeliveryResult(EmailDeliveryStatus.SKIPPED, 0, null);
        }

        List<String> recipients = resolveRecipientEmails(scope);
        if (recipients.isEmpty()) {
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.SKIPPED,
                    0,
                    "No enabled account email addresses matched scope"
            );
        }

        String subject = String.format(
                "[Low Stock Alert] %s (%s) - %d left",
                alert.getProductName(),
                alert.getProductSku(),
                alert.getCurrentQuantity()
        );
        String textBody = buildPlainTextBody(alert);
        String htmlBody = buildHtmlBody(alert);

        try {
            if (!resendApiKey.isEmpty()) {
                sendViaResend(recipients, subject, textBody, htmlBody);
            } else {
                sendViaSmtp(recipients, subject, textBody, htmlBody);
            }
            return new EmailDeliveryResult(EmailDeliveryStatus.SENT, recipients.size(), null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.FAILED,
                    recipients.size(),
                    "Email delivery interrupted"
            );
        } catch (Exception ex) {
            log.warn("Low-stock email delivery failed for product={}: {}", alert.getProductSku(), ex.getMessage());
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.FAILED,
                    recipients.size(),
                    truncate(ex.getMessage() != null ? ex.getMessage() : "Email delivery failed", 500)
            );
        }
    }

    private void sendViaResend(List<String> recipients, String subject, String textBody, String htmlBody)
            throws Exception {
        String fromAddress = !mailFrom.isEmpty() ? mailFrom : DEFAULT_RESEND_FROM;
        for (int start = 0; start < recipients.size(); start += BCC_BATCH_SIZE) {
            List<String> batch = recipients.subList(start, Math.min(start + BCC_BATCH_SIZE, recipients.size()));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("from", fromAddress);
            payload.put("to", List.of(extractEmailAddress(fromAddress)));
            payload.put("bcc", batch);
            payload.put("subject", subject);
            payload.put("text", textBody);
            payload.put("html", htmlBody);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(RESEND_ENDPOINT))
                    .timeout(HTTP_TIMEOUT)
                    .header("Authorization", "Bearer " + resendApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "Resend API returned HTTP " + response.statusCode() + ": " + truncate(response.body(), 200)
                );
            }
        }
    }

    private void sendViaSmtp(List<String> recipients, String subject, String textBody, String htmlBody)
            throws Exception {
        String fromAddress = !mailFrom.isEmpty() ? mailFrom : smtpUsername;
        if (fromAddress.isEmpty()) {
            throw new IllegalStateException("MAIL_FROM or SMTP_USERNAME must be configured for SMTP delivery");
        }
        for (int start = 0; start < recipients.size(); start += BCC_BATCH_SIZE) {
            List<String> batch = recipients.subList(start, Math.min(start + BCC_BATCH_SIZE, recipients.size()));
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress);
            helper.setTo(extractEmailAddress(fromAddress));
            helper.setBcc(batch.toArray(String[]::new));
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);
            mailSender.send(message);
        }
    }

    private static String buildPlainTextBody(LowStockAlert alert) {
        return String.format(
                "Low-Stock Alert%n%nProduct: %s%nSKU: %s%nStock Change: %d -> %d (Threshold: <= %d)%nTrigger: %s%nReason: %s%n",
                alert.getProductName(),
                alert.getProductSku(),
                alert.getPreviousQuantity(),
                alert.getCurrentQuantity(),
                alert.getThreshold(),
                alert.getTriggerType(),
                alert.getReason() != null ? alert.getReason() : "-"
        );
    }

    private static String buildHtmlBody(LowStockAlert alert) {
        String safeName = HtmlUtils.htmlEscape(alert.getProductName());
        String safeSku = HtmlUtils.htmlEscape(alert.getProductSku());
        String safeTrigger = HtmlUtils.htmlEscape(alert.getTriggerType());
        String safeReason = HtmlUtils.htmlEscape(alert.getReason() != null ? alert.getReason() : "-");

        return """
                <div style="font-family: Arial, sans-serif; max-width: 560px; margin: 0 auto; padding: 20px; background: #0f172a; color: #e2e8f0; border-radius: 12px;">
                  <h2 style="margin: 0 0 12px; color: #fbbf24;">Low-Stock Alert</h2>
                  <p style="margin: 0 0 16px; color: #cbd5e1;">
                    <strong>%s</strong> (<code style="color:#a5b4fc;">%s</code>) has dropped to or below the configured low-stock threshold.
                  </p>
                  <table style="width: 100%%; border-collapse: collapse; font-size: 14px;">
                    <tr><td style="padding: 6px 0; color: #94a3b8;">Stock Change</td><td style="padding: 6px 0; font-weight: bold; color: #fbbf24;">%d &rarr; %d units (Threshold &le; %d)</td></tr>
                    <tr><td style="padding: 6px 0; color: #94a3b8;">Trigger</td><td style="padding: 6px 0;">%s</td></tr>
                    <tr><td style="padding: 6px 0; color: #94a3b8;">Reason</td><td style="padding: 6px 0;">%s</td></tr>
                  </table>
                </div>
                """.formatted(
                safeName,
                safeSku,
                alert.getPreviousQuantity(),
                alert.getCurrentQuantity(),
                alert.getThreshold(),
                safeTrigger,
                safeReason
        );
    }

    private static String extractEmailAddress(String from) {
        int lt = from.indexOf('<');
        int gt = from.indexOf('>');
        if (lt >= 0 && gt > lt) {
            return from.substring(lt + 1, gt).trim();
        }
        return from.trim();
    }

    private static String trimToEmpty(String value) {
        return value != null ? value.trim() : "";
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
