package com.quickcart.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.quickcart.dto.InventoryDtos.AdjustStockRequest;
import com.quickcart.dto.OrderDtos.CheckoutRequest;
import com.quickcart.dto.OrderDtos.OrderResponse;
import com.quickcart.entity.Category;
import com.quickcart.entity.InventoryMovement;
import com.quickcart.entity.Order;
import com.quickcart.entity.OrderStatus;
import com.quickcart.entity.Product;
import com.quickcart.entity.Role;
import com.quickcart.entity.User;
import com.quickcart.repository.CartRepository;
import com.quickcart.repository.InventoryMovementRepository;
import com.quickcart.repository.OrderRepository;
import com.quickcart.repository.ProductRepository;
import com.quickcart.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderAndInventoryUnitTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private InventoryService inventoryService;

    @Mock
    private InventoryMovementRepository movementRepository;

    @Mock
    private ProductService productService;

    @InjectMocks
    private OrderService orderService;

    private InventoryService realInventoryService;
    private User customer;

    @BeforeEach
    void setUp() {
        realInventoryService = new InventoryService(productRepository, movementRepository, productService);

        customer = new User();
        customer.setId(10L);
        customer.setFullName("Harish S");
        customer.setEmail("harish@example.com");
        customer.setRole(Role.CUSTOMER);
    }

    @Test
    void checkout_withDuplicateIdempotencyKey_returnsExistingOrderWithoutDeductingStock() {
        Order existingOrder = new Order();
        existingOrder.setId(99L);
        existingOrder.setOrderNumber("QC-20261206-ABCDEF");
        existingOrder.setUser(customer);
        existingOrder.setIdempotencyKey("idem-key-123");
        existingOrder.setStatus(OrderStatus.PLACED);
        existingOrder.setPaymentMethod("SIMULATED_CARD");
        existingOrder.setPaymentStatus("SIMULATED_PAID");
        existingOrder.setShippingAddress("42 MG Road, Bengaluru");
        existingOrder.setTotalAmount(new BigDecimal("2499.00"));
        when(userRepository.findByEmailIgnoreCase("harish@example.com")).thenReturn(Optional.of(customer));
        when(orderRepository.findByUserIdAndIdempotencyKey(10L, "idem-key-123"))
                .thenReturn(Optional.of(existingOrder));

        CheckoutRequest req = new CheckoutRequest("42 MG Road, Bengaluru", "SIMULATED_CARD", null);
        OrderResponse response = orderService.checkout("harish@example.com", req, "idem-key-123");

        assertEquals(99L, response.orderId());
        assertEquals("QC-20261206-ABCDEF", response.orderNumber());
        verify(cartRepository, never()).findByUserIdWithItems(any());
        verify(inventoryService, never()).deductStockForOrder(any(), any(Integer.class), any());
    }

    @Test
    void cancelMyOrder_whenAlreadyShipped_throwsIllegalArgumentException() {
        Order shippedOrder = new Order();
        shippedOrder.setId(55L);
        shippedOrder.setOrderNumber("QC-20261206-SHIP01");
        shippedOrder.setUser(customer);
        shippedOrder.setStatus(OrderStatus.SHIPPED);

        when(userRepository.findByEmailIgnoreCase("harish@example.com")).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdWithItemsAndUser(55L)).thenReturn(Optional.of(shippedOrder));

        assertThrows(
                IllegalArgumentException.class,
                () -> orderService.cancelMyOrder("harish@example.com", 55L, "Changed my mind")
        );
        verify(inventoryService, never()).restoreStockForCancellation(any(), any(Integer.class), any(), any());
    }

    @Test
    void adjustStock_recordsSignedDeltaAndAuditReason() {
        Category cat = new Category();
        cat.setId(1L);
        cat.setName("Electronics");

        Product product = new Product();
        product.setId(7L);
        product.setCategory(cat);
        product.setName("USB-C Hub");
        product.setStockQuantity(12);
        product.setLowStockThreshold(5);

        when(productRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        realInventoryService.adjustStock(7L, new AdjustStockRequest(9, "Cycle count damaged units"));

        assertEquals(9, product.getStockQuantity());
        ArgumentCaptor<InventoryMovement> captor = ArgumentCaptor.forClass(InventoryMovement.class);
        verify(movementRepository).save(captor.capture());

        InventoryMovement recorded = captor.getValue();
        assertEquals(-3, recorded.getQuantityChange());
        assertEquals(12, recorded.getStockBefore());
        assertEquals(9, recorded.getStockAfter());
        assertEquals("Cycle count damaged units", recorded.getReason());
    }
}