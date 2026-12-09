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
import java.util.Set;

/**
 * Delivers low-stock alert emails to enabled user accounts using:
 * <ol>
 *   <li><b>Brevo HTTPS API</b> ({@code BREVO_API_KEY} + {@code MAIL_FROM} — works on Render
 *       free tier over HTTPS and supports verified {@code @gmail.com} senders without a custom domain),</li>
 *   <li><b>Resend HTTPS API</b> ({@code RESEND_API_KEY}), or</li>
 *   <li><b>Standard SMTP</b> ({@code SMTP_HOST} via {@link JavaMailSender}),</li>
 * </ol>
 * falling back cleanly to {@code SKIPPED} when no mail transport is configured.
 * Never logs or exposes API keys, credentials, or raw upstream response bodies.
 */
@Slf4j
@Service
public class LowStockEmailService {

    private static final String BREVO_ENDPOINT = "https://api.brevo.com/v3/smtp/email";
    private static final String RESEND_ENDPOINT = "https://api.resend.com/emails";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(8);
    private static final int BATCH_SIZE = 50;
    private static final String DEFAULT_SENDER_NAME = "Inventory Manager";
    private static final String DEFAULT_RESEND_FROM = "Inventory Manager <onboarding@resend.dev>";

    /**
     * RFC 2606 / RFC 6761 reserved non-routable placeholder domains skipped automatically
     * so seeded local/demo accounts (e.g. {@code manager@example.com}) never cause hard bounces.
     */
    private static final Set<String> RESERVED_PLACEHOLDER_DOMAINS = Set.of(
            "example.com",
            "example.org",
            "example.net",
            "localhost",
            "inventory.local"
    );

    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final JavaMailSender mailSender;
    private final HttpClient httpClient;
    private final String brevoApiKey;
    private final String resendApiKey;
    private final String mailFrom;
    private final String smtpHost;
    private final String smtpUsername;

    @Autowired
    public LowStockEmailService(
            UserRepository userRepository,
            ObjectMapper objectMapper,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.alerts.email.brevo-api-key:}") String brevoApiKey,
            @Value("${app.alerts.email.resend-api-key:}") String resendApiKey,
            @Value("${app.alerts.email.from:}") String mailFrom,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${spring.mail.username:}") String smtpUsername) {
        this(
                userRepository,
                objectMapper,
                mailSenderProvider.getIfAvailable(),
                HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build(),
                brevoApiKey,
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
            String brevoApiKey,
            String resendApiKey,
            String mailFrom,
            String smtpHost,
            String smtpUsername) {
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.mailSender = mailSender;
        this.httpClient = httpClient;
        this.brevoApiKey = trimToEmpty(brevoApiKey);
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

    public String activeProviderName() {
        if (!brevoApiKey.isEmpty()) {
            return "BREVO";
        }
        if (!resendApiKey.isEmpty()) {
            return "RESEND";
        }
        if (mailSender != null && !smtpHost.isEmpty()) {
            return "SMTP";
        }
        return "NONE";
    }

    public boolean isEmailProviderConfigured() {
        return !"NONE".equals(activeProviderName());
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
                if (isDeliverableEmail(trimmed)) {
                    deduplicated.putIfAbsent(trimmed.toLowerCase(Locale.ROOT), trimmed);
                }
            }
        }
        return new ArrayList<>(deduplicated.values());
    }

    public EmailDeliveryResult sendLowStockEmail(LowStockAlert alert, EmailRecipientScope scope) {
        String provider = activeProviderName();
        if ("NONE".equals(provider)) {
            return new EmailDeliveryResult(EmailDeliveryStatus.SKIPPED, 0, null);
        }

        List<String> recipients = resolveRecipientEmails(scope);
        if (recipients.isEmpty()) {
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.SKIPPED,
                    0,
                    "No deliverable enabled account emails matched scope"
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
            switch (provider) {
                case "BREVO" -> sendViaBrevo(recipients, subject, textBody, htmlBody);
                case "RESEND" -> sendViaResend(recipients, subject, textBody, htmlBody);
                default -> sendViaSmtp(recipients, subject, textBody, htmlBody);
            }
            return new EmailDeliveryResult(EmailDeliveryStatus.SENT, recipients.size(), null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.FAILED,
                    recipients.size(),
                    "Email delivery interrupted"
            );
        } catch (SafeDeliveryException ex) {
            log.warn("Low-stock email delivery failed via {} for product={}: {}",
                    provider, alert.getProductSku(), ex.getMessage());
            return new EmailDeliveryResult(EmailDeliveryStatus.FAILED, recipients.size(), ex.getMessage());
        } catch (Exception ex) {
            log.warn("Low-stock email transport error via {} for product={} (type={})",
                    provider, alert.getProductSku(), ex.getClass().getSimpleName());
            return new EmailDeliveryResult(
                    EmailDeliveryStatus.FAILED,
                    recipients.size(),
                    provider + " email delivery failed (network or configuration error)"
            );
        }
    }

    private void sendViaBrevo(List<String> recipients, String subject, String textBody, String htmlBody)
            throws Exception {
        String senderEmail = extractEmailAddress(mailFrom);
        if (senderEmail.isEmpty() || !senderEmail.contains("@")) {
            throw new SafeDeliveryException("MAIL_FROM must be set to your verified Brevo sender email");
        }
        String senderName = extractDisplayName(mailFrom, DEFAULT_SENDER_NAME);

        for (int start = 0; start < recipients.size(); start += BATCH_SIZE) {
            List<String> batch = recipients.subList(start, Math.min(start + BATCH_SIZE, recipients.size()));
            List<Map<String, Object>> versions = new ArrayList<>(batch.size());
            for (String recipient : batch) {
                versions.add(Map.of("to", List.of(Map.of("email", recipient))));
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sender", Map.of("name", senderName, "email", senderEmail));
            payload.put("subject", subject);
            payload.put("textContent", textBody);
            payload.put("htmlContent", htmlBody);
            payload.put("messageVersions", versions);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BREVO_ENDPOINT))
                    .timeout(HTTP_TIMEOUT)
                    .header("accept", "application/json")
                    .header("api-key", brevoApiKey)
                    .header("content-type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new SafeDeliveryException(
                        "Brevo API rejected request (HTTP " + status + ") — verify BREVO_API_KEY and verified MAIL_FROM"
                );
            }
        }
    }

    private void sendViaResend(List<String> recipients, String subject, String textBody, String htmlBody)
            throws Exception {
        String fromHeader = !mailFrom.isEmpty() ? mailFrom : DEFAULT_RESEND_FROM;
        String senderEmail = extractEmailAddress(fromHeader);

        for (int start = 0; start < recipients.size(); start += BATCH_SIZE) {
            List<String> batch = recipients.subList(start, Math.min(start + BATCH_SIZE, recipients.size()));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("from", fromHeader);
            if (batch.size() == 1) {
                payload.put("to", List.of(batch.getFirst()));
            } else {
                List<String> bcc = batch.stream()
                        .filter(email -> !email.equalsIgnoreCase(senderEmail))
                        .toList();
                payload.put("to", List.of(senderEmail));
                if (!bcc.isEmpty()) {
                    payload.put("bcc", bcc);
                }
            }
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
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new SafeDeliveryException(
                        "Resend API rejected request (HTTP " + status + ") — verify RESEND_API_KEY and MAIL_FROM"
                );
            }
        }
    }

    private void sendViaSmtp(List<String> recipients, String subject, String textBody, String htmlBody)
            throws Exception {
        String fromHeader = !mailFrom.isEmpty() ? mailFrom : smtpUsername;
        String senderEmail = extractEmailAddress(fromHeader);
        if (senderEmail.isEmpty()) {
            throw new SafeDeliveryException("MAIL_FROM or SMTP_USERNAME must be configured for SMTP delivery");
        }
        for (int start = 0; start < recipients.size(); start += BATCH_SIZE) {
            List<String> batch = recipients.subList(start, Math.min(start + BATCH_SIZE, recipients.size()));
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromHeader);
            if (batch.size() == 1) {
                helper.setTo(batch.getFirst());
            } else {
                List<String> bcc = batch.stream()
                        .filter(email -> !email.equalsIgnoreCase(senderEmail))
                        .toList();
                helper.setTo(senderEmail);
                if (!bcc.isEmpty()) {
                    helper.setBcc(bcc.toArray(String[]::new));
                }
            }
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);
            mailSender.send(message);
        }
    }

    static boolean isDeliverableEmail(String email) {
        int at = email.lastIndexOf('@');
        if (at <= 0 || at == email.length() - 1) {
            return false;
        }
        String domain = email.substring(at + 1).toLowerCase(Locale.ROOT);
        if (RESERVED_PLACEHOLDER_DOMAINS.contains(domain)) {
            return false;
        }
        return !domain.endsWith(".example")
                && !domain.endsWith(".invalid")
                && !domain.endsWith(".local")
                && !domain.endsWith(".localhost");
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
        if (from == null || from.isBlank()) {
            return "";
        }
        int lt = from.indexOf('<');
        int gt = from.indexOf('>');
        if (lt >= 0 && gt > lt) {
            return from.substring(lt + 1, gt).trim();
        }
        return from.trim();
    }

    private static String extractDisplayName(String from, String fallback) {
        if (from == null || from.isBlank()) {
            return fallback;
        }
        int lt = from.indexOf('<');
        if (lt > 0) {
            String prefix = from.substring(0, lt).trim().replace("\"", "");
            if (!prefix.isEmpty()) {
                return prefix;
            }
        }
        return fallback;
    }

    private static String trimToEmpty(String value) {
        return value != null ? value.trim() : "";
    }

    private static final class SafeDeliveryException extends RuntimeException {
        SafeDeliveryException(String safeMessage) {
            super(safeMessage);
        }
    }
}
