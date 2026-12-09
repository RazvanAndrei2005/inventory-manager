package com.inventory.manager.dto;

import com.inventory.manager.entity.AlertDeliveryStatus;
import com.inventory.manager.entity.EmailDeliveryStatus;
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
    private EmailDeliveryStatus emailStatus;
    private int emailRecipientCount;
    private String emailErrorMessage;
    private Instant createdAt;

    public LowStockAlertResponseDto(Long id, Long productId, String productName, String productSku,
                                      int previousQuantity, int currentQuantity, int threshold,
                                      String triggerType, String reason, AlertDeliveryStatus deliveryStatus,
                                      Integer httpStatus, String errorMessage, Instant createdAt) {
        this(id, productId, productName, productSku, previousQuantity, currentQuantity, threshold,
                triggerType, reason, deliveryStatus, httpStatus, errorMessage,
                EmailDeliveryStatus.SKIPPED, 0, null, createdAt);
    }
}
