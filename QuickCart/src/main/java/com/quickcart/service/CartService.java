package com.quickcart.service;

import com.quickcart.dto.CartDtos.AddToCartRequest;
import com.quickcart.dto.CartDtos.CartItemResponse;
import com.quickcart.dto.CartDtos.CartResponse;
import com.quickcart.dto.CartDtos.UpdateCartItemRequest;
import com.quickcart.entity.Cart;
import com.quickcart.entity.CartItem;
import com.quickcart.entity.Product;
import com.quickcart.entity.User;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.CartItemRepository;
import com.quickcart.repository.CartRepository;
import com.quickcart.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final ProductService productService;

    public CartService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            UserRepository userRepository,
            ProductService productService) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.userRepository = userRepository;
        this.productService = productService;
    }

    @Transactional
    public CartResponse getCartForUser(String email) {
        Cart cart = getOrCreateCart(email);
        return toCartResponse(cart);
    }

    @Transactional
    public CartResponse addItem(String email, AddToCartRequest request) {
        Cart cart = getOrCreateCart(email);
        Product product = productService.findActiveEntityById(request.productId());

        CartItem existingItem = cartItemRepository
                .findByCartIdAndProductId(cart.getId(), product.getId())
                .orElse(null);

        int newQuantity = (existingItem != null ? existingItem.getQuantity() : 0) + request.quantity();
        validateStock(product, newQuantity);

        if (existingItem != null) {
            existingItem.setQuantity(newQuantity);
            cartItemRepository.save(existingItem);
        } else {
            CartItem newItem = new CartItem(cart, product, newQuantity);
            cart.getItems().add(newItem);
            cartItemRepository.save(newItem);
        }

        return reloadAndMapCart(cart.getUser().getId());
    }

    @Transactional
    public CartResponse updateItemQuantity(String email, Long itemId, UpdateCartItemRequest request) {
        Cart cart = getOrCreateCart(email);
        CartItem item = findOwnedCartItem(cart, itemId);

        Product product = productService.findActiveEntityById(item.getProduct().getId());
        validateStock(product, request.quantity());

        item.setQuantity(request.quantity());
        cartItemRepository.save(item);

        return reloadAndMapCart(cart.getUser().getId());
    }

    @Transactional
    public CartResponse removeItem(String email, Long itemId) {
        Cart cart = getOrCreateCart(email);
        CartItem item = findOwnedCartItem(cart, itemId);

        cart.getItems().remove(item);
        cartRepository.save(cart);

        return reloadAndMapCart(cart.getUser().getId());
    }

    @Transactional
    public CartResponse clearCart(String email) {
        Cart cart = getOrCreateCart(email);
        cart.getItems().clear();
        cartRepository.save(cart);

        return reloadAndMapCart(cart.getUser().getId());
    }

    private Cart getOrCreateCart(String email) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));

        return cartRepository.findByUserIdWithItems(user.getId())
                .orElseGet(() -> cartRepository.save(new Cart(user)));
    }

    private CartItem findOwnedCartItem(Cart cart, Long itemId) {
        CartItem item = cartItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found with id: " + itemId));

        if (!item.getCart().getId().equals(cart.getId())) {
            throw new ResourceNotFoundException("Cart item not found with id: " + itemId);
        }
        return item;
    }

    private void validateStock(Product product, int requestedQuantity) {
        int available = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        if (requestedQuantity > available) {
            throw new IllegalArgumentException(
                    "Insufficient stock for '" + product.getName() + "'. Available: " + available);
        }
    }

    private CartResponse reloadAndMapCart(Long userId) {
        Cart freshCart = cartRepository.findByUserIdWithItems(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart not found for user"));
        return toCartResponse(freshCart);
    }

    private CartResponse toCartResponse(Cart cart) {
        List<CartItemResponse> itemResponses = cart.getItems().stream()
                .sorted(Comparator.comparing(CartItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(item -> {
                    Product p = item.getProduct();
                    BigDecimal lineTotal = p.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                    return new CartItemResponse(
                            item.getId(),
                            p.getId(),
                            p.getName(),
                            p.getImageUrl(),
                            p.getPrice(),
                            item.getQuantity(),
                            p.getStockQuantity(),
                            lineTotal
                    );
                })
                .toList();

        int totalItems = itemResponses.stream()
                .mapToInt(CartItemResponse::quantity)
                .sum();

        BigDecimal grandTotal = itemResponses.stream()
                .map(CartItemResponse::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(cart.getId(), itemResponses, totalItems, grandTotal);
    }
}