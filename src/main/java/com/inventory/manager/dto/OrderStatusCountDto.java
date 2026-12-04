package com.inventory.manager.dto;

import com.inventory.manager.entity.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OrderStatusCountDto {
    private OrderStatus status;
    private long count;
}
