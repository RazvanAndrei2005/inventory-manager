package com.inventory.manager.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AnalyticsSummaryDto {
    private String scope;
    private int days;
    private long totalProducts;
    private long totalCategories;
    private long totalStockUnits;
    private BigDecimal inventoryValue;
    private long lowStockCount;
    private long totalOrders;
    private BigDecimal totalRevenue;
    private BigDecimal windowRevenue;
    private List<DailyRevenuePointDto> dailyRevenue;
    private List<OrderStatusCountDto> ordersByStatus;
    private List<TopProductDto> topProducts;
}
