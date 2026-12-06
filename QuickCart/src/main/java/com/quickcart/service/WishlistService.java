package com.quickcart.service;

import com.quickcart.dto.CartDtos.AddToCartRequest;
import com.quickcart.dto.CartDtos.CartResponse;
import com.quickcart.dto.WishlistDtos.WishlistItemResponse;
import com.quickcart.entity.Product;
import com.quickcart.entity.User;
import com.quickcart.entity.WishlistItem;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.UserRepository;
import com.quickcart.repository.WishlistItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WishlistService {

    private final WishlistItemRepository wishlistRepository;
    private final UserRepository userRepository;
    private final ProductService productService;
    private final CartService cartService;

    public WishlistService(
            WishlistItemRepository wishlistRepository,
            UserRepository userRepository,
            ProductService productService,
            CartService cartService) {
        this.wishlistRepository = wishlistRepository;
        this.userRepository = userRepository;
        this.productService = productService;
        this.cartService = cartService;
    }

    @Transactional(readOnly = true)
    public List<WishlistItemResponse> getMyWishlist(String email) {
        User user = findUserByEmail(email);
        return wishlistRepository.findByUserIdWithProduct(user.getId())
                .stream()
                .filter(w -> Boolean.TRUE.equals(w.getProduct().getActive()))
                .map(this::toWishlistItemResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Long> getMyWishlistProductIds(String email) {
        User user = findUserByEmail(email);
        return wishlistRepository.findByUserIdWithProduct(user.getId())
                .stream()
                .filter(w -> Boolean.TRUE.equals(w.getProduct().getActive()))
                .map(w -> w.getProduct().getId())
                .toList();
    }

    @Transactional
    public WishlistItemResponse addToWishlist(String email, Long productId) {
        User user = findUserByEmail(email);
        Product product = productService.findActiveEntityById(productId);

        WishlistItem item = wishlistRepository.findByUserIdAndProductId(user.getId(), product.getId())
                .orElseGet(() -> wishlistRepository.save(new WishlistItem(user, product)));

        return toWishlistItemResponse(item);
    }

    @Transactional
    public void removeFromWishlist(String email, Long productId) {
        User user = findUserByEmail(email);
        wishlistRepository.deleteByUserIdAndProductId(user.getId(), productId);
    }

    @Transactional
    public CartResponse moveToCart(String email, Long productId) {
        User user = findUserByEmail(email);
        CartResponse updatedCart = cartService.addItem(email, new AddToCartRequest(productId, 1));
        wishlistRepository.deleteByUserIdAndProductId(user.getId(), productId);
        return updatedCart;
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
    }

    private WishlistItemResponse toWishlistItemResponse(WishlistItem item) {
        return new WishlistItemResponse(
                item.getId(),
                productService.toProductResponse(item.getProduct()),
                item.getCreatedAt()
        );
    }
}