package com.inventory.manager.dto;

import com.inventory.manager.entity.AlertDeliveryStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LowStockAlertResponseDto {
    private Long id;
    private Long productId;
    private String productName;
    private String productSku;
    private int previousQuantity;
    private int currentQuantity;
    private int threshold;
    private String triggerType;
    private String reason;
    private AlertDeliveryStatus deliveryStatus;
    private Integer httpStatus;
    private String errorMessage;
    private Instant createdAt;
}
