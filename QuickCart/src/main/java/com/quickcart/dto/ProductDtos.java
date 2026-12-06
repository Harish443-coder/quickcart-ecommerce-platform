package com.quickcart.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class ProductDtos {

    private ProductDtos() {}

    public record CategoryRequest(
            @NotBlank(message = "Category name is required")
            @Size(max = 100, message = "Category name must not exceed 100 characters")
            String name,

            @Size(max = 255, message = "Description must not exceed 255 characters")
            String description
    ) {}

    public record CategoryResponse(
            Long id,
            String name,
            String description,
            boolean active,
            long productCount
    ) {}

    public record CreateProductRequest(
            @NotNull(message = "Category ID is required")
            Long categoryId,

            @NotBlank(message = "Product name is required")
            @Size(max = 150, message = "Product name must not exceed 150 characters")
            String name,

            String description,

            @NotNull(message = "Price is required")
            @DecimalMin(value = "0.00", message = "Price must be zero or greater")
            BigDecimal price,

            @NotNull(message = "Stock quantity is required")
            @Min(value = 0, message = "Stock quantity cannot be negative")
            Integer stockQuantity,

            @Min(value = 0, message = "Low-stock threshold cannot be negative")
            Integer lowStockThreshold,

            @Size(max = 500, message = "Image URL must not exceed 500 characters")
            String imageUrl
    ) {}

    public record UpdateProductRequest(
            @NotNull(message = "Category ID is required")
            Long categoryId,

            @NotBlank(message = "Product name is required")
            @Size(max = 150, message = "Product name must not exceed 150 characters")
            String name,

            String description,

            @NotNull(message = "Price is required")
            @DecimalMin(value = "0.00", message = "Price must be zero or greater")
            BigDecimal price,

            @Min(value = 0, message = "Low-stock threshold cannot be negative")
            Integer lowStockThreshold,

            @Size(max = 500, message = "Image URL must not exceed 500 characters")
            String imageUrl,

            Boolean active
    ) {}

    public record ProductResponse(
            Long id,
            Long categoryId,
            String categoryName,
            String name,
            String description,
            BigDecimal price,
            Integer stockQuantity,
            Integer lowStockThreshold,
            boolean inStock,
            boolean lowStock,
            boolean active,
            String imageUrl,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}
}