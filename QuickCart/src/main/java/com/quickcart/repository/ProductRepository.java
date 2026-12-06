package com.quickcart.repository;

import com.quickcart.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);
    @Query("""
           SELECT p FROM Product p
           JOIN FETCH p.category c
           WHERE p.id = :id
           """)
    Optional<Product> findByIdWithCategory(@Param("id") Long id);

    @Query(
        value = """
                SELECT p FROM Product p
                JOIN FETCH p.category c
                WHERE p.active = true
                  AND (:categoryId IS NULL OR c.id = :categoryId)
                  AND (:keyword IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                       OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
                  AND (:minPrice IS NULL OR p.price >= :minPrice)
                  AND (:maxPrice IS NULL OR p.price <= :maxPrice)
                  AND (:inStockOnly = false OR p.stockQuantity > 0)
                """,
        countQuery = """
                SELECT COUNT(p) FROM Product p
                WHERE p.active = true
                  AND (:categoryId IS NULL OR p.category.id = :categoryId)
                  AND (:keyword IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                       OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
                  AND (:minPrice IS NULL OR p.price >= :minPrice)
                  AND (:maxPrice IS NULL OR p.price <= :maxPrice)
                  AND (:inStockOnly = false OR p.stockQuantity > 0)
                """
    )
    Page<Product> searchActiveProducts(
            @Param("categoryId") Long categoryId,
            @Param("keyword") String keyword,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            @Param("inStockOnly") boolean inStockOnly,
            Pageable pageable);

    @Query("""
           SELECT p FROM Product p
           JOIN FETCH p.category c
           ORDER BY p.createdAt DESC
           """)
    List<Product> findAllWithCategoryOrderByCreatedAtDesc();

    @Query("""
           SELECT p FROM Product p
           JOIN FETCH p.category c
           WHERE p.active = true AND p.stockQuantity <= p.lowStockThreshold
           ORDER BY p.stockQuantity ASC
           """)
    List<Product> findLowStockProducts();

    long countByCategoryIdAndActiveTrue(Long categoryId);
}