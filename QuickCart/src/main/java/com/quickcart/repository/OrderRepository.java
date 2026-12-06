package com.quickcart.repository;

import com.quickcart.entity.Order;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {
       @Query("""
           SELECT DISTINCT o FROM Order o
           LEFT JOIN FETCH o.items i
           LEFT JOIN FETCH i.product p
           JOIN FETCH o.user u
           WHERE o.user.id = :userId AND o.idempotencyKey = :idempotencyKey
           """)
    Optional<Order> findByUserIdAndIdempotencyKey(
            @Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey);

    @Query("""
           SELECT DISTINCT o FROM Order o
           LEFT JOIN FETCH o.items i
           LEFT JOIN FETCH i.product p
           WHERE o.user.id = :userId
           ORDER BY o.createdAt DESC
           """)
    List<Order> findByUserIdWithItemsOrderByCreatedAtDesc(@Param("userId") Long userId);

    @Query("""
           SELECT DISTINCT o FROM Order o
           LEFT JOIN FETCH o.items i
           LEFT JOIN FETCH i.product p
           JOIN FETCH o.user u
           WHERE o.id = :orderId
           """)
    Optional<Order> findByIdWithItemsAndUser(@Param("orderId") Long orderId);

    @Query("""
           SELECT DISTINCT o FROM Order o
           LEFT JOIN FETCH o.items i
           LEFT JOIN FETCH i.product p
           JOIN FETCH o.user u
           ORDER BY o.createdAt DESC
           """)
    List<Order> findAllWithItemsAndUserOrderByCreatedAtDesc();
}