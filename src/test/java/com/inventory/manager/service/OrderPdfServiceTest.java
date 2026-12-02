package com.inventory.manager.service;

import com.inventory.manager.dto.OrderItemResponseDto;
import com.inventory.manager.dto.OrderResponseDto;
import com.inventory.manager.entity.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class OrderPdfServiceTest {

    private final OrderPdfService orderPdfService = new OrderPdfService();

    private OrderResponseDto sampleOrder() {
        return new OrderResponseDto(
                42L,
                1L,
                "alice",
                OrderStatus.CONFIRMED,
                new BigDecimal("1050.00"),
                List.of(
                        new OrderItemResponseDto(1L, 10L, "Laptop", "SKU-1", 1, new BigDecimal("1000.00"), new BigDecimal("1000.00")),
                        new OrderItemResponseDto(2L, 11L, "Mouse", "SKU-2", 2, new BigDecimal("25.00"), new BigDecimal("50.00"))
                ),
                Instant.parse("2026-11-28T12:00:00Z"),
                Instant.parse("2026-11-28T12:05:00Z")
        );
    }

    @Test
    void generateInvoice_producesValidPdfBytes() {
        byte[] pdf = orderPdfService.generateInvoice(sampleOrder());

        assertThat(pdf.length).isGreaterThan(500);
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void generatePackingSlip_producesValidPdfBytes() {
        byte[] pdf = orderPdfService.generatePackingSlip(sampleOrder());

        assertThat(pdf.length).isGreaterThan(500);
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void formatCurrency_usesDotDecimalSeparatorRegardlessOfJvmLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertThat(OrderPdfService.formatCurrency(new BigDecimal("1050.50"))).isEqualTo("$1050.50");
        } finally {
            Locale.setDefault(previous);
        }
    }
}
