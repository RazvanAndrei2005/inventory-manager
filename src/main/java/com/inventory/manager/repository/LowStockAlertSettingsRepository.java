package com.inventory.manager.repository;

import com.inventory.manager.entity.LowStockAlertSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LowStockAlertSettingsRepository extends JpaRepository<LowStockAlertSettings, Long> {
}
