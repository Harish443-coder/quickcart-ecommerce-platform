package com.quickcart.dto;

import com.quickcart.dto.ProductDtos.ProductResponse;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public final class WishlistDtos {

    private WishlistDtos() {}

    public record AddToWishlistRequest(
            @NotNull(message = "Product ID is required")
            Long productId
    ) {}

    public record WishlistItemResponse(
            Long id,
            ProductResponse product,
            LocalDateTime addedAt
    ) {}
}