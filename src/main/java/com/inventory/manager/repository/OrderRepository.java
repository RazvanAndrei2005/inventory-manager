package com.inventory.manager.repository;

import com.inventory.manager.entity.Order;
import com.inventory.manager.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    @Override
    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    Optional<Order> findById(Long id);

    @Override
    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    Page<Order> findAll(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    List<Order> findAll(Sort sort);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    Page<Order> findByUserId(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    List<Order> findByUserId(Long userId, Sort sort);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    List<Order> findByStatus(OrderStatus status, Sort sort);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    Page<Order> findByUserIdAndStatus(Long userId, OrderStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "items", "items.product"})
    List<Order> findByUserIdAndStatus(Long userId, OrderStatus status, Sort sort);

    @Query("SELECT o.status, COUNT(o) FROM Order o GROUP BY o.status")
    List<Object[]> countAllOrdersByStatus();

    @Query("SELECT o.status, COUNT(o) FROM Order o WHERE o.user.id = :userId GROUP BY o.status")
    List<Object[]> countOrdersByStatusForUser(@Param("userId") Long userId);

    @Query("SELECT SUM(o.totalAmount) FROM Order o WHERE o.status <> :excludedStatus")
    BigDecimal sumTotalRevenueExcludingStatus(@Param("excludedStatus") OrderStatus excludedStatus);

    @Query("SELECT SUM(o.totalAmount) FROM Order o WHERE o.user.id = :userId AND o.status <> :excludedStatus")
    BigDecimal sumUserRevenueExcludingStatus(@Param("userId") Long userId, @Param("excludedStatus") OrderStatus excludedStatus);

    @Query("SELECT o.createdAt, o.totalAmount FROM Order o WHERE o.status <> :excludedStatus AND o.createdAt >= :since")
    List<Object[]> findOrderTimestampsAndTotalsSince(@Param("excludedStatus") OrderStatus excludedStatus, @Param("since") Instant since);

    @Query("SELECT o.createdAt, o.totalAmount FROM Order o WHERE o.user.id = :userId AND o.status <> :excludedStatus AND o.createdAt >= :since")
    List<Object[]> findUserOrderTimestampsAndTotalsSince(
            @Param("userId") Long userId,
            @Param("excludedStatus") OrderStatus excludedStatus,
            @Param("since") Instant since);
}
