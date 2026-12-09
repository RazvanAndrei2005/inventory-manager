package com.inventory.manager.event;

public record LowStockDetectedEvent(
        Long productId,
        String productName,
        String productSku,
        int previousQuantity,
        int currentQuantity,
        int threshold,
        String triggerType,
        String reason
) {
}
