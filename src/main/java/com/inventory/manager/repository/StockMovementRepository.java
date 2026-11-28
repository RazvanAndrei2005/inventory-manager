package com.inventory.manager.repository;

import com.inventory.manager.entity.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StockMovementRepository extends JpaRepository<StockMovement, Long>, JpaSpecificationExecutor<StockMovement> {

    @Override
    @EntityGraph(attributePaths = {"product", "createdBy"})
    Page<StockMovement> findAll(Specification<StockMovement> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"product", "createdBy"})
    List<StockMovement> findAll(Specification<StockMovement> spec, Sort sort);
}
