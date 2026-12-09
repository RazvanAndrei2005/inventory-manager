package com.inventory.manager.integration;

import com.inventory.manager.dto.LowStockAlertSettingsUpdateDto;
import com.inventory.manager.dto.OrderItemRequestDto;
import com.inventory.manager.dto.OrderRequestDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.EmailRecipientScope;
import com.inventory.manager.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LowStockAlertControllerIntegrationTest extends AbstractIntegrationTest {

    @Test
    void alertsEndpoints_enforceRbacAndUpdateSettings() throws Exception {
        String adminToken = loginAndGetToken("admin", "admin123");
        String managerToken = loginAndGetToken("manager", "manager123");
        String userToken = registerAndGetToken("alert_user", "alert_user@example.com", "password123");

        mockMvc.perform(get("/api/alerts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/alerts/settings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.threshold").value(5));

        LowStockAlertSettingsUpdateDto updateReq = new LowStockAlertSettingsUpdateDto(
                true, 8, "https://discord.com/api/webhooks/999/SECRET_WEBHOOK_KEY_1234");

        // MANAGER cannot modify global alert settings -> 403
        mockMvc.perform(put("/api/alerts/settings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden());

        // ADMIN updates threshold & webhook -> 200 with masked webhook (raw secret token never exposed)
        mockMvc.perform(put("/api/alerts/settings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threshold").value(8))
                .andExpect(jsonPath("$.webhookConfigured").value(true))
                .andExpect(jsonPath("$.maskedWebhookUrl").value("https://discord.com/••••1234"))
                .andExpect(jsonPath("$.webhookUrl").doesNotExist());

        // ADMIN clears the saved webhook explicitly before running local-log test alert
        LowStockAlertSettingsUpdateDto clearReq = new LowStockAlertSettingsUpdateDto(
                true, 8, null, true, true, EmailRecipientScope.ALL_USERS);
        mockMvc.perform(put("/api/alerts/settings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(clearReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.webhookConfigured").value(false))
                .andExpect(jsonPath("$.maskedWebhookUrl").isEmpty());

        // MANAGER can trigger manual test alert -> 200 (LOGGED locally since webhook was cleared)
        mockMvc.perform(post("/api/alerts/test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productSku").value("SKU-ALERT-TEST"))
                .andExpect(jsonPath("$.deliveryStatus").value("LOGGED"));
    }

    @Test
    void placingOrderCrossingThreshold_recordsAlertAfterCommit_andRollbackEmitsNoAlert() throws Exception {
        String managerToken = loginAndGetToken("manager", "manager123");
        String buyerToken = registerAndGetToken("alert_buyer", "alert_buyer@example.com", "password123");

        Category category = categoryRepository.save(new Category(null, "Peripherals", "Gear"));
        Product product = productRepository.save(
                new Product(null, "Mechanical Keyboard", "SKU-ALR-1", new BigDecimal("99.00"), 8, null, category)
        );

        // Failed order (requests 20 > stock 8) rolls back and must NOT emit any alert
        OrderRequestDto failedOrder = new OrderRequestDto(List.of(new OrderItemRequestDto(product.getId(), 20)));
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(failedOrder)))
                .andExpect(status().isBadRequest());
        assertThat(lowStockAlertRepository.count()).isZero();

        // Valid order drops stock 8 -> 4 (crosses default threshold 5) and triggers AFTER_COMMIT alert
        OrderRequestDto validOrder = new OrderRequestDto(List.of(new OrderItemRequestDto(product.getId(), 4)));
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validOrder)))
                .andExpect(status().isCreated());

        // Async @TransactionalEventListener(AFTER_COMMIT) executes on task executor shortly after commit
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (lowStockAlertRepository.count() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }

        mockMvc.perform(get("/api/alerts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].productSku").value("SKU-ALR-1"))
                .andExpect(jsonPath("$.content[0].previousQuantity").value(8))
                .andExpect(jsonPath("$.content[0].currentQuantity").value(4))
                .andExpect(jsonPath("$.content[0].deliveryStatus").value("LOGGED"));
    }
}
