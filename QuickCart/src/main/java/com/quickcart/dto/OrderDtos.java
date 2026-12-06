package com.quickcart.dto;

import com.quickcart.entity.OrderStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {}

    public record CheckoutRequest(
            @NotBlank(message = "Shipping address is required")
            @Size(max = 255, message = "Shipping address must not exceed 255 characters")
            String shippingAddress,

            @Size(max = 30, message = "Payment method must not exceed 30 characters")
            String paymentMethod,

            @Size(max = 500, message = "Notes must not exceed 500 characters")
            String notes
    ) {}

    public record UpdateOrderStatusRequest(
            @NotNull(message = "Order status is required")
            OrderStatus status
    ) {}

    public record CancelOrderRequest(
            @Size(max = 255, message = "Cancellation reason must not exceed 255 characters")
            String reason
    ) {}

    public record OrderItemResponse(
            Long itemId,
            Long productId,
            String productName,
            BigDecimal unitPrice,
            Integer quantity,
            BigDecimal subtotal
    ) {}

    public record OrderResponse(
            Long orderId,
            String orderNumber,
            Long userId,
            String customerName,
            String customerEmail,
            String status,
            String paymentMethod,
            String paymentStatus,
            String shippingAddress,
            String notes,
            BigDecimal totalAmount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<OrderItemResponse> items
    ) {}
}