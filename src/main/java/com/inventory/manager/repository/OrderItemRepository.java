package com.inventory.manager.repository;

import com.inventory.manager.entity.OrderItem;
import com.inventory.manager.entity.OrderStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    boolean existsByProductId(Long productId);

    @Query("""
            SELECT i.product.id, i.product.name, i.product.sku, SUM(i.quantity), SUM(i.unitPrice * i.quantity)
            FROM OrderItem i
            JOIN i.order o
            WHERE o.status <> :excludedStatus
            GROUP BY i.product.id, i.product.name, i.product.sku
            ORDER BY SUM(i.quantity) DESC, SUM(i.unitPrice * i.quantity) DESC
            """)
    List<Object[]> findTopProductsExcludingStatus(@Param("excludedStatus") OrderStatus excludedStatus, Pageable pageable);

    @Query("""
            SELECT i.product.id, i.product.name, i.product.sku, SUM(i.quantity), SUM(i.unitPrice * i.quantity)
            FROM OrderItem i
            JOIN i.order o
            WHERE o.user.id = :userId AND o.status <> :excludedStatus
            GROUP BY i.product.id, i.product.name, i.product.sku
            ORDER BY SUM(i.quantity) DESC, SUM(i.unitPrice * i.quantity) DESC
            """)
    List<Object[]> findTopProductsForUserExcludingStatus(
            @Param("userId") Long userId,
            @Param("excludedStatus") OrderStatus excludedStatus,
            Pageable pageable);
}
