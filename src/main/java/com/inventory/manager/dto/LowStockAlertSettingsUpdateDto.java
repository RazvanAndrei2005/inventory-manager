package com.inventory.manager.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LowStockAlertSettingsUpdateDto {

    private boolean enabled;

    @Min(value = 0, message = "Threshold must be at least 0")
    @Max(value = 10000, message = "Threshold must not exceed 10,000")
    private int threshold;

    @Size(max = 512, message = "Webhook URL must not exceed 512 characters")
    private String webhookUrl;
}
