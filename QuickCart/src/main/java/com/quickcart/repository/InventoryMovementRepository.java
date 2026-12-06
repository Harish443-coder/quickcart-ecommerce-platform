package com.quickcart.repository;

import com.quickcart.entity.InventoryMovement;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {

    @Query("""
           SELECT m FROM InventoryMovement m
           JOIN FETCH m.product p
           LEFT JOIN FETCH m.order o
           WHERE m.product.id = :productId
           ORDER BY m.createdAt DESC
           """)
    List<InventoryMovement> findByProductIdWithDetails(@Param("productId") Long productId);

    @Query(
        value = """
                SELECT m FROM InventoryMovement m
                JOIN FETCH m.product p
                LEFT JOIN FETCH m.order o
                ORDER BY m.createdAt DESC
                """,
        countQuery = "SELECT COUNT(m) FROM InventoryMovement m"
    )
    Page<InventoryMovement> findAllWithDetails(Pageable pageable);
}