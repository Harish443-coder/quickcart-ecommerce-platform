package com.quickcart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class InventoryDtos {

    private InventoryDtos() {}

    public record ReplenishStockRequest(
            @NotNull(message = "Quantity to add is required")
            @Min(value = 1, message = "Replenishment quantity must be at least 1")
            Integer quantityToAdd,

            @Size(max = 255, message = "Reason must not exceed 255 characters")
            String reason
    ) {}

    public record AdjustStockRequest(
            @NotNull(message = "New stock quantity is required")
            @Min(value = 0, message = "Stock quantity cannot be negative")
            Integer newStockQuantity,

            @NotBlank(message = "Audit reason is required for manual stock adjustments")
            @Size(max = 255, message = "Reason must not exceed 255 characters")
            String reason
    ) {}

    public record InventoryMovementResponse(
            Long id,
            Long productId,
            String productName,
            Long orderId,
            String orderNumber,
            String movementType,
            int quantityChange,
            int stockBefore,
            int stockAfter,
            String reason,
            LocalDateTime createdAt
    ) {}
}