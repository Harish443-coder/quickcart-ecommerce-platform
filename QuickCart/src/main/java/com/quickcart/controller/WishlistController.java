package com.quickcart.controller;

import com.quickcart.dto.CartDtos.CartResponse;
import com.quickcart.dto.WishlistDtos.AddToWishlistRequest;
import com.quickcart.dto.WishlistDtos.WishlistItemResponse;
import com.quickcart.service.WishlistService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wishlist")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    public ResponseEntity<List<WishlistItemResponse>> getMyWishlist(Authentication authentication) {
        return ResponseEntity.ok(wishlistService.getMyWishlist(authentication.getName()));
    }

    @GetMapping("/ids")
    public ResponseEntity<List<Long>> getMyWishlistProductIds(Authentication authentication) {
        return ResponseEntity.ok(wishlistService.getMyWishlistProductIds(authentication.getName()));
    }

    @PostMapping
    public ResponseEntity<WishlistItemResponse> addToWishlist(
            Authentication authentication,
            @Valid @RequestBody AddToWishlistRequest request) {
        WishlistItemResponse saved = wishlistService.addToWishlist(authentication.getName(), request.productId());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PostMapping("/{productId}/move-to-cart")
    public ResponseEntity<CartResponse> moveToCart(
            Authentication authentication,
            @PathVariable Long productId) {
        return ResponseEntity.ok(wishlistService.moveToCart(authentication.getName(), productId));
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> removeFromWishlist(
            Authentication authentication,
            @PathVariable Long productId) {
        wishlistService.removeFromWishlist(authentication.getName(), productId);
        return ResponseEntity.noContent().build();
    }
}