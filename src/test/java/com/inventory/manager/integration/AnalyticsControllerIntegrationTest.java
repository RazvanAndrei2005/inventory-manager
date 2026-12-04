package com.inventory.manager.integration;

import com.inventory.manager.dto.OrderItemRequestDto;
import com.inventory.manager.dto.OrderRequestDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalyticsControllerIntegrationTest extends AbstractIntegrationTest {

    @Test
    void summary_enforcesScopeIsolation_excludesCancelledRevenue_andValidatesParams() throws Exception {
        String managerToken = loginAndGetToken("manager", "manager123");
        String buyerAToken = registerAndGetToken("buyer_a", "buyera@example.com", "password123");
        String buyerBToken = registerAndGetToken("buyer_b", "buyerb@example.com", "password123");

        mockMvc.perform(get("/api/analytics/summary"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/analytics/summary")
                        .param("scope", "store")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/analytics/summary")
                        .param("days", "0")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        Category category = categoryRepository.save(new Category(null, "Hardware", "Components"));
        Product keyboard = productRepository.save(new Product(null, "Keyboard", "SKU-AN-1", new BigDecimal("100.00"), 10, null, category));
        Product mouse = productRepository.save(new Product(null, "Mouse", "SKU-AN-2", new BigDecimal("50.00"), 4, null, category));

        // Buyer A places 2 orders and cancels 1 of them
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OrderRequestDto(List.of(
                                new OrderItemRequestDto(keyboard.getId(), 2)
                        )))))
                .andExpect(status().isCreated());

        String cancelledOrderBody = mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OrderRequestDto(List.of(
                                new OrderItemRequestDto(mouse.getId(), 1)
                        )))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode cancelledNode = objectMapper.readTree(cancelledOrderBody);
        long cancelledOrderId = cancelledNode.get("id").asLong();

        mockMvc.perform(post("/api/orders/{id}/cancel", cancelledOrderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerAToken))
                .andExpect(status().isOk());

        // Buyer B places 1 order
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OrderRequestDto(List.of(
                                new OrderItemRequestDto(mouse.getId(), 2)
                        )))))
                .andExpect(status().isCreated());

        // Buyer A summary is isolated to Buyer A (1 active $200 order + 1 cancelled order)
        mockMvc.perform(get("/api/analytics/summary")
                        .param("days", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("my"))
                .andExpect(jsonPath("$.totalOrders").value(2))
                .andExpect(jsonPath("$.totalRevenue").value(200.00))
                .andExpect(jsonPath("$.windowRevenue").value(200.00))
                .andExpect(jsonPath("$.dailyRevenue", hasSize(7)))
                .andExpect(jsonPath("$.topProducts", hasSize(1)))
                .andExpect(jsonPath("$.topProducts[0].productSku").value("SKU-AN-1"));

        // Manager summary sees store-wide metrics ($200 + $100 = $300 active revenue, 3 total orders)
        mockMvc.perform(get("/api/analytics/summary")
                        .param("days", "14")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("store"))
                .andExpect(jsonPath("$.totalProducts").value(2))
                .andExpect(jsonPath("$.lowStockCount").value(1))
                .andExpect(jsonPath("$.totalOrders").value(3))
                .andExpect(jsonPath("$.totalRevenue").value(300.00))
                .andExpect(jsonPath("$.dailyRevenue", hasSize(14)))
                .andExpect(jsonPath("$.topProducts", hasSize(2)));
    }
}
