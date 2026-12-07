package com.inventory.manager.service;

import com.inventory.manager.dto.AnalyticsSummaryDto;
import com.inventory.manager.dto.DailyRevenuePointDto;
import com.inventory.manager.dto.OrderStatusCountDto;
import com.inventory.manager.dto.TopProductDto;
import com.inventory.manager.entity.OrderStatus;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.OrderItemRepository;
import com.inventory.manager.repository.OrderRepository;
import com.inventory.manager.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AnalyticsService {

    private static final int LOW_STOCK_THRESHOLD = 5;
    private static final int TOP_PRODUCTS_LIMIT = 5;

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final Clock clock;

    @Autowired
    public AnalyticsService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository) {
        this(productRepository, categoryRepository, orderRepository, orderItemRepository, Clock.systemUTC());
    }

    AnalyticsService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            Clock clock) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AnalyticsSummaryDto getSummary(Long currentUserId, boolean isPrivileged, int days, String requestedScope) {
        return getSummary(currentUserId, isPrivileged, days, requestedScope, "UTC");
    }

    @Transactional(readOnly = true)
    public AnalyticsSummaryDto getSummary(
            Long currentUserId,
            boolean isPrivileged,
            int days,
            String requestedScope,
            String tz) {
        if (days < 1 || days > 90) {
            throw new BadRequestException("Days must be between 1 and 90");
        }
        ZoneId zone = parseZoneId(tz);

        String scope = resolveScope(requestedScope, isPrivileged);
        boolean storeScope = "store".equals(scope);

        long totalProducts = productRepository.count();
        long totalCategories = categoryRepository.count();
        Long rawStockUnits = productRepository.sumTotalStockUnits();
        long totalStockUnits = rawStockUnits != null ? rawStockUnits : 0L;
        BigDecimal inventoryValue = scaleMoney(productRepository.sumInventoryValue());
        long lowStockCount = productRepository.countByStockQuantityLessThanEqual(LOW_STOCK_THRESHOLD);

        List<Object[]> statusRows = storeScope
                ? orderRepository.countAllOrdersByStatus()
                : orderRepository.countOrdersByStatusForUser(currentUserId);
        EnumMap<OrderStatus, Long> statusMap = new EnumMap<>(OrderStatus.class);
        for (OrderStatus s : OrderStatus.values()) {
            statusMap.put(s, 0L);
        }
        long totalOrders = 0L;
        for (Object[] row : statusRows) {
            OrderStatus status = (OrderStatus) row[0];
            long count = ((Number) row[1]).longValue();
            statusMap.put(status, count);
            totalOrders += count;
        }
        List<OrderStatusCountDto> ordersByStatus = new ArrayList<>(OrderStatus.values().length);
        for (OrderStatus s : OrderStatus.values()) {
            ordersByStatus.add(new OrderStatusCountDto(s, statusMap.get(s)));
        }

        BigDecimal totalRevenue = scaleMoney(storeScope
                ? orderRepository.sumTotalRevenueExcludingStatus(OrderStatus.CANCELLED)
                : orderRepository.sumUserRevenueExcludingStatus(currentUserId, OrderStatus.CANCELLED));

        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate startDate = today.minusDays(days - 1L);
        Instant since = startDate.atStartOfDay(zone).toInstant();

        Map<LocalDate, DailyBucket> buckets = new LinkedHashMap<>();
        for (int i = 0; i < days; i++) {
            buckets.put(startDate.plusDays(i), new DailyBucket());
        }

        List<Object[]> recentOrders = storeScope
                ? orderRepository.findOrderTimestampsAndTotalsSince(OrderStatus.CANCELLED, since)
                : orderRepository.findUserOrderTimestampsAndTotalsSince(currentUserId, OrderStatus.CANCELLED, since);
        for (Object[] row : recentOrders) {
            Instant createdAt = (Instant) row[0];
            BigDecimal amount = (BigDecimal) row[1];
            LocalDate date = createdAt.atZone(zone).toLocalDate();
            DailyBucket bucket = buckets.get(date);
            if (bucket != null && amount != null) {
                bucket.revenue = bucket.revenue.add(amount);
                bucket.orderCount++;
            }
        }

        BigDecimal windowRevenue = BigDecimal.ZERO;
        List<DailyRevenuePointDto> dailyRevenue = new ArrayList<>(days);
        for (Map.Entry<LocalDate, DailyBucket> entry : buckets.entrySet()) {
            BigDecimal dayRev = scaleMoney(entry.getValue().revenue);
            windowRevenue = windowRevenue.add(dayRev);
            dailyRevenue.add(new DailyRevenuePointDto(
                    entry.getKey().toString(),
                    dayRev,
                    entry.getValue().orderCount
            ));
        }

        List<Object[]> topRows = storeScope
                ? orderItemRepository.findTopProductsExcludingStatus(OrderStatus.CANCELLED, PageRequest.of(0, TOP_PRODUCTS_LIMIT))
                : orderItemRepository.findTopProductsForUserExcludingStatus(currentUserId, OrderStatus.CANCELLED, PageRequest.of(0, TOP_PRODUCTS_LIMIT));
        List<TopProductDto> topProducts = topRows.stream()
                .map(row -> new TopProductDto(
                        ((Number) row[0]).longValue(),
                        (String) row[1],
                        (String) row[2],
                        ((Number) row[3]).longValue(),
                        scaleMoney((BigDecimal) row[4])
                ))
                .toList();

        return new AnalyticsSummaryDto(
                scope,
                days,
                totalProducts,
                totalCategories,
                totalStockUnits,
                inventoryValue,
                lowStockCount,
                totalOrders,
                totalRevenue,
                scaleMoney(windowRevenue),
                dailyRevenue,
                ordersByStatus,
                topProducts
        );
    }

    private static ZoneId parseZoneId(String tz) {
        if (tz == null || tz.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(tz.trim());
        } catch (DateTimeException ex) {
            throw new BadRequestException("Invalid timezone: " + tz);
        }
    }

    private static String resolveScope(String requestedScope, boolean isPrivileged) {
        if (requestedScope == null || requestedScope.isBlank()) {
            return isPrivileged ? "store" : "my";
        }
        String normalized = requestedScope.trim().toLowerCase(Locale.ROOT);
        if (!"store".equals(normalized) && !"my".equals(normalized)) {
            throw new BadRequestException("Scope must be 'store' or 'my'");
        }
        if ("store".equals(normalized) && !isPrivileged) {
            throw new AccessDeniedException("Only ADMIN or MANAGER can view store-wide analytics");
        }
        return normalized;
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static final class DailyBucket {
        BigDecimal revenue = BigDecimal.ZERO;
        long orderCount = 0L;
    }
}
