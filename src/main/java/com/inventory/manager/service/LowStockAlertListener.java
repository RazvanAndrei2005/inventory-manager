package com.inventory.manager.service;

import com.inventory.manager.event.LowStockDetectedEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Delivers low-stock alerts asynchronously only after the stock-mutating database
 * transaction commits, preventing phantom notifications on rolled-back orders.
 */
@Component
public class LowStockAlertListener {

    private final LowStockAlertService lowStockAlertService;

    public LowStockAlertListener(LowStockAlertService lowStockAlertService) {
        this.lowStockAlertService = lowStockAlertService;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLowStockDetected(LowStockDetectedEvent event) {
        lowStockAlertService.recordAndDeliver(event);
    }
}
