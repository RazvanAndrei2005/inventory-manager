package com.inventory.manager.repository;

import com.inventory.manager.entity.LowStockAlert;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LowStockAlertRepository extends JpaRepository<LowStockAlert, Long> {

    Page<LowStockAlert> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
