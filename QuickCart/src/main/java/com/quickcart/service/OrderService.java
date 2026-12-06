package com.quickcart.service;

import com.quickcart.dto.OrderDtos.CheckoutRequest;
import com.quickcart.dto.OrderDtos.OrderItemResponse;
import com.quickcart.dto.OrderDtos.OrderResponse;
import com.quickcart.entity.Cart;
import com.quickcart.entity.CartItem;
import com.quickcart.entity.Order;
import com.quickcart.entity.OrderItem;
import com.quickcart.entity.OrderStatus;
import com.quickcart.entity.Product;
import com.quickcart.entity.Role;
import com.quickcart.entity.User;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.CartRepository;
import com.quickcart.repository.OrderRepository;
import com.quickcart.repository.ProductRepository;
import com.quickcart.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private static final Set<String> ALLOWED_SIMULATED_PAYMENT_METHODS =
            Set.of("SIMULATED_CARD", "SIMULATED_UPI", "SIMULATED_COD");

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryService inventoryService;

    public OrderService(
            OrderRepository orderRepository,
            CartRepository cartRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            InventoryService inventoryService) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.inventoryService = inventoryService;
    }

    @Transactional
    public OrderResponse checkout(String email, CheckoutRequest request, String idempotencyKey) {
        User user = findUserByEmail(email);

        String cleanKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;

        // 1. Idempotency check: return existing order if this key was already processed
        if (cleanKey != null) {
            Optional<Order> existing = orderRepository.findByUserIdAndIdempotencyKey(user.getId(), cleanKey);
            if (existing.isPresent()) {
                return toOrderResponse(existing.get());
            }
        }

        Cart cart = cartRepository.findByUserIdWithItems(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Your shopping cart is empty"));

        if (cart.getItems().isEmpty()) {
            throw new IllegalArgumentException("Your shopping cart is empty");
        }

        String paymentMethod = resolvePaymentMethod(request.paymentMethod());
        String paymentStatus = "SIMULATED_COD".equals(paymentMethod)
                ? "SIMULATED_COD_PENDING"
                : "SIMULATED_PAID";

        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setUser(user);
        order.setIdempotencyKey(cleanKey);
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentMethod(paymentMethod);
        order.setPaymentStatus(paymentStatus);
        order.setShippingAddress(request.shippingAddress().trim());
        order.setNotes(request.notes() != null && !request.notes().isBlank() ? request.notes().trim() : null);

        // Sort cart items by productId ascending before acquiring PESSIMISTIC_WRITE locks to prevent deadlocks
        List<CartItem> sortedItems = cart.getItems().stream()
                .sorted(Comparator.comparing(ci -> ci.getProduct().getId()))
                .toList();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (CartItem cartItem : sortedItems) {
            Product lockedProduct = productRepository.findByIdForUpdate(cartItem.getProduct().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

            BigDecimal unitPrice = lockedProduct.getPrice();
            OrderItem orderItem = new OrderItem(lockedProduct, cartItem.getQuantity(), unitPrice);
            order.addItem(orderItem);

            totalAmount = totalAmount.add(orderItem.getSubtotal());
        }

        order.setTotalAmount(totalAmount);
        Order savedOrder = orderRepository.save(order);

        // Deduct locked stock and record STOCK_SOLD movement linked to savedOrder
        for (OrderItem savedItem : savedOrder.getItems()) {
            Product lockedProduct = productRepository.findByIdForUpdate(savedItem.getProduct().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
            inventoryService.deductStockForOrder(lockedProduct, savedItem.getQuantity(), savedOrder);
        }

        // Clear cart items atomically inside the same transaction
        cart.getItems().clear();
        cartRepository.save(cart);

        return toOrderResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getMyOrders(String email) {
        User user = findUserByEmail(email);
        return orderRepository.findByUserIdWithItemsOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(this::toOrderResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(String email, Long orderId) {
        User user = findUserByEmail(email);
        Order order = orderRepository.findByIdWithItemsAndUser(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        boolean isOwner = order.getUser().getId().equals(user.getId());
        boolean isAdmin = user.getRole() == Role.ADMIN;
        if (!isOwner && !isAdmin) {
            throw new ResourceNotFoundException("Order not found with id: " + orderId);
        }

        return toOrderResponse(order);
    }

    @Transactional
    public OrderResponse cancelMyOrder(String email, Long orderId, String reason) {
        User user = findUserByEmail(email);
        Order order = orderRepository.findByIdWithItemsAndUser(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        if (!order.getUser().getId().equals(user.getId())) {
            throw new ResourceNotFoundException("Order not found with id: " + orderId);
        }

        if (order.getStatus() != OrderStatus.PLACED && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new IllegalArgumentException(
                    "Orders in status " + order.getStatus() + " can no longer be cancelled by customer");
        }

        String auditReason = (reason != null && !reason.isBlank())
                ? "Customer cancelled order " + order.getOrderNumber() + ": " + reason.trim()
                : "Customer cancelled order " + order.getOrderNumber();

        return applyCancellation(order, auditReason);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrdersForAdmin() {
        return orderRepository.findAllWithItemsAndUserOrderByCreatedAtDesc()
                .stream()
                .map(this::toOrderResponse)
                .toList();
    }

    @Transactional
    public OrderResponse updateOrderStatus(Long orderId, OrderStatus newStatus) {
        Order order = orderRepository.findByIdWithItemsAndUser(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        OrderStatus currentStatus = order.getStatus();
        if (currentStatus == OrderStatus.CANCELLED || currentStatus == OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Cannot change status of an order that is already " + currentStatus);
        }

        if (newStatus == OrderStatus.CANCELLED) {
            return applyCancellation(order, "Admin cancelled order " + order.getOrderNumber());
        }

        if (newStatus == OrderStatus.DELIVERED && "SIMULATED_COD_PENDING".equals(order.getPaymentStatus())) {
            order.setPaymentStatus("SIMULATED_PAID");
        }

        order.setStatus(newStatus);
        return toOrderResponse(orderRepository.save(order));
    }

    private OrderResponse applyCancellation(Order order, String auditReason) {
        List<OrderItem> sortedItems = order.getItems().stream()
                .sorted(Comparator.comparing(oi -> oi.getProduct().getId()))
                .toList();

        for (OrderItem item : sortedItems) {
            inventoryService.restoreStockForCancellation(
                    item.getProduct().getId(),
                    item.getQuantity(),
                    order,
                    auditReason
            );
        }

        if ("SIMULATED_PAID".equals(order.getPaymentStatus())) {
            order.setPaymentStatus("SIMULATED_REFUNDED");
        } else if ("SIMULATED_COD_PENDING".equals(order.getPaymentStatus())) {
            order.setPaymentStatus("SIMULATED_VOIDED");
        }

        order.setStatus(OrderStatus.CANCELLED);
        return toOrderResponse(orderRepository.save(order));
    }

    private String resolvePaymentMethod(String rawMethod) {
        if (rawMethod == null || rawMethod.isBlank()) {
            return "SIMULATED_CARD";
        }
        String normalized = rawMethod.trim().toUpperCase();
        if (!ALLOWED_SIMULATED_PAYMENT_METHODS.contains(normalized)) {
            throw new IllegalArgumentException(
                    "Unsupported payment method. Use SIMULATED_CARD, SIMULATED_UPI, or SIMULATED_COD");
        }
        return normalized;
    }

    private String generateOrderNumber() {
        String datePart = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String randomPart = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return "QC-" + datePart + "-" + randomPart;
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
    }

    private OrderResponse toOrderResponse(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems().stream()
                .sorted(Comparator.comparing(OrderItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(item -> new OrderItemResponse(
                        item.getId(),
                        item.getProduct().getId(),
                        item.getProductName(),
                        item.getUnitPrice(),
                        item.getQuantity(),
                        item.getSubtotal()
                ))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getUser().getId(),
                order.getUser().getFullName(),
                order.getUser().getEmail(),
                order.getStatus().name(),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.getShippingAddress(),
                order.getNotes(),
                order.getTotalAmount(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                itemResponses
        );
    }
}