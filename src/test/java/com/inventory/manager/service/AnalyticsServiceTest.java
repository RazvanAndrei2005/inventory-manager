package com.inventory.manager.service;

import com.inventory.manager.dto.AnalyticsSummaryDto;
import com.inventory.manager.entity.OrderStatus;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.OrderItemRepository;
import com.inventory.manager.repository.OrderRepository;
import com.inventory.manager.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    private AnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC);
        analyticsService = new AnalyticsService(
                productRepository,
                categoryRepository,
                orderRepository,
                orderItemRepository,
                fixedClock
        );
    }

    @Test
    void getSummary_returnsStoreMetricsWithContiguousZeroFilledDailySeries() {
        when(productRepository.count()).thenReturn(4L);
        when(categoryRepository.count()).thenReturn(2L);
        when(productRepository.sumTotalStockUnits()).thenReturn(55L);
        when(productRepository.sumInventoryValue()).thenReturn(new BigDecimal("4250.5"));
        when(productRepository.countByStockQuantityLessThanEqual(5)).thenReturn(1L);

        when(orderRepository.countAllOrdersByStatus()).thenReturn(List.of(
                new Object[]{OrderStatus.PENDING, 2L},
                new Object[]{OrderStatus.DELIVERED, 3L},
                new Object[]{OrderStatus.CANCELLED, 1L}
        ));
        when(orderRepository.sumTotalRevenueExcludingStatus(OrderStatus.CANCELLED))
                .thenReturn(new BigDecimal("1800.00"));
        when(orderRepository.findOrderTimestampsAndTotalsSince(eq(OrderStatus.CANCELLED), any(Instant.class)))
                .thenReturn(List.of(
                        new Object[]{Instant.parse("2026-12-03T10:15:00Z"), new BigDecimal("250.00")},
                        new Object[]{Instant.parse("2026-12-05T08:00:00Z"), new BigDecimal("120.50")},
                        new Object[]{Instant.parse("2026-12-05T11:30:00Z"), new BigDecimal("79.50")}
                ));
        when(orderItemRepository.findTopProductsExcludingStatus(OrderStatus.CANCELLED, PageRequest.of(0, 5)))
                .thenReturn(List.<Object[]>of(
                        new Object[]{10L, "Keyboard", "SKU-KB", 8L, new BigDecimal("960.00")}
                ));

        AnalyticsSummaryDto summary = analyticsService.getSummary(1L, true, 7, null);

        assertThat(summary.getScope()).isEqualTo("store");
        assertThat(summary.getDays()).isEqualTo(7);
        assertThat(summary.getTotalProducts()).isEqualTo(4L);
        assertThat(summary.getTotalCategories()).isEqualTo(2L);
        assertThat(summary.getTotalStockUnits()).isEqualTo(55L);
        assertThat(summary.getInventoryValue()).isEqualByComparingTo("4250.50");
        assertThat(summary.getLowStockCount()).isEqualTo(1L);
        assertThat(summary.getTotalOrders()).isEqualTo(6L);
        assertThat(summary.getTotalRevenue()).isEqualByComparingTo("1800.00");
        assertThat(summary.getWindowRevenue()).isEqualByComparingTo("450.00");

        assertThat(summary.getDailyRevenue()).hasSize(7);
        assertThat(summary.getDailyRevenue().getFirst().getDate()).isEqualTo("2026-11-29");
        assertThat(summary.getDailyRevenue().getFirst().getRevenue()).isEqualByComparingTo("0.00");
        assertThat(summary.getDailyRevenue().get(4).getDate()).isEqualTo("2026-12-03");
        assertThat(summary.getDailyRevenue().get(4).getRevenue()).isEqualByComparingTo("250.00");
        assertThat(summary.getDailyRevenue().get(4).getOrderCount()).isEqualTo(1L);
        assertThat(summary.getDailyRevenue().getLast().getDate()).isEqualTo("2026-12-05");
        assertThat(summary.getDailyRevenue().getLast().getRevenue()).isEqualByComparingTo("200.00");
        assertThat(summary.getDailyRevenue().getLast().getOrderCount()).isEqualTo(2L);

        assertThat(summary.getOrdersByStatus()).hasSize(OrderStatus.values().length);
        assertThat(summary.getTopProducts()).hasSize(1);
        assertThat(summary.getTopProducts().getFirst().getUnitsSold()).isEqualTo(8L);
    }

    @Test
    void getSummary_defaultsToMyScopeForNonPrivilegedUser_andHandlesNullSums() {
        when(productRepository.count()).thenReturn(0L);
        when(categoryRepository.count()).thenReturn(0L);
        when(productRepository.sumTotalStockUnits()).thenReturn(null);
        when(productRepository.sumInventoryValue()).thenReturn(null);
        when(productRepository.countByStockQuantityLessThanEqual(5)).thenReturn(0L);
        when(orderRepository.countOrdersByStatusForUser(9L)).thenReturn(List.of());
        when(orderRepository.sumUserRevenueExcludingStatus(9L, OrderStatus.CANCELLED)).thenReturn(null);
        when(orderRepository.findUserOrderTimestampsAndTotalsSince(eq(9L), eq(OrderStatus.CANCELLED), any(Instant.class)))
                .thenReturn(List.of());
        when(orderItemRepository.findTopProductsForUserExcludingStatus(9L, OrderStatus.CANCELLED, PageRequest.of(0, 5)))
                .thenReturn(List.of());

        AnalyticsSummaryDto summary = analyticsService.getSummary(9L, false, 14, null);

        assertThat(summary.getScope()).isEqualTo("my");
        assertThat(summary.getTotalStockUnits()).isZero();
        assertThat(summary.getInventoryValue()).isEqualByComparingTo("0.00");
        assertThat(summary.getTotalRevenue()).isEqualByComparingTo("0.00");
        assertThat(summary.getDailyRevenue()).hasSize(14);
        verify(orderRepository, never()).countAllOrdersByStatus();
    }

    @Test
    void getSummary_validatesDaysAndScopeAuthorization() {
        assertThatThrownBy(() -> analyticsService.getSummary(1L, true, 0, "store"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> analyticsService.getSummary(1L, true, 91, "store"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> analyticsService.getSummary(1L, true, 14, "global"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> analyticsService.getSummary(9L, false, 14, "store"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> analyticsService.getSummary(1L, true, 7, "store", "Mars/Olympus"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid timezone");
    }

    @Test
    void getSummary_bucketsDailyRevenueAccordingToClientTimezone() {
        when(productRepository.count()).thenReturn(1L);
        when(categoryRepository.count()).thenReturn(1L);
        when(productRepository.sumTotalStockUnits()).thenReturn(10L);
        when(productRepository.sumInventoryValue()).thenReturn(new BigDecimal("100.00"));
        when(productRepository.countByStockQuantityLessThanEqual(5)).thenReturn(0L);
        when(orderRepository.countAllOrdersByStatus()).thenReturn(List.of());
        when(orderRepository.sumTotalRevenueExcludingStatus(OrderStatus.CANCELLED))
                .thenReturn(new BigDecimal("99.00"));
        // 2026-12-04T23:30:00Z is 2026-12-05T01:30:00+02:00 in Europe/Bucharest
        when(orderRepository.findOrderTimestampsAndTotalsSince(eq(OrderStatus.CANCELLED), any(Instant.class)))
                .thenReturn(List.<Object[]>of(
                        new Object[]{Instant.parse("2026-12-04T23:30:00Z"), new BigDecimal("99.00")}
                ));
        when(orderItemRepository.findTopProductsExcludingStatus(OrderStatus.CANCELLED, PageRequest.of(0, 5)))
                .thenReturn(List.of());

        AnalyticsSummaryDto summary = analyticsService.getSummary(1L, true, 3, "store", "Europe/Bucharest");

        assertThat(summary.getDailyRevenue()).hasSize(3);
        assertThat(summary.getDailyRevenue().get(1).getDate()).isEqualTo("2026-12-04");
        assertThat(summary.getDailyRevenue().get(1).getRevenue()).isEqualByComparingTo("0.00");
        assertThat(summary.getDailyRevenue().getLast().getDate()).isEqualTo("2026-12-05");
        assertThat(summary.getDailyRevenue().getLast().getRevenue()).isEqualByComparingTo("99.00");
        assertThat(summary.getDailyRevenue().getLast().getOrderCount()).isEqualTo(1L);
    }
}
