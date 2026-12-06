package com.quickcart.service;

import com.quickcart.dto.InventoryDtos.AdjustStockRequest;
import com.quickcart.dto.InventoryDtos.InventoryMovementResponse;
import com.quickcart.dto.InventoryDtos.ReplenishStockRequest;
import com.quickcart.dto.ProductDtos.ProductResponse;
import com.quickcart.entity.InventoryMovement;
import com.quickcart.entity.MovementType;
import com.quickcart.entity.Order;
import com.quickcart.entity.Product;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.InventoryMovementRepository;
import com.quickcart.repository.ProductRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private final ProductRepository productRepository;
    private final InventoryMovementRepository movementRepository;
    private final ProductService productService;

    public InventoryService(
            ProductRepository productRepository,
            InventoryMovementRepository movementRepository,
            ProductService productService) {
        this.productRepository = productRepository;
        this.movementRepository = movementRepository;
        this.productService = productService;
    }

    @Transactional
    public Product deductStockForOrder(Product lockedProduct, int quantity, Order order) {
        if (!Boolean.TRUE.equals(lockedProduct.getActive())) {
            throw new IllegalArgumentException("Product is no longer available: " + lockedProduct.getName());
        }

        int before = lockedProduct.getStockQuantity() != null ? lockedProduct.getStockQuantity() : 0;
        if (quantity > before) {
            throw new IllegalArgumentException(
                    "Insufficient stock for '" + lockedProduct.getName() + "'. Available: " + before);
        }

        int after = before - quantity;
        lockedProduct.setStockQuantity(after);
        Product saved = productRepository.save(lockedProduct);

        recordMovement(
                saved,
                order,
                MovementType.STOCK_SOLD,
                -quantity,
                before,
                after,
                "Sold via order " + order.getOrderNumber()
        );
        return saved;
    }

    @Transactional
    public Product restoreStockForCancellation(Long productId, int quantity, Order order, String reason) {
        Product lockedProduct = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        int before = lockedProduct.getStockQuantity() != null ? lockedProduct.getStockQuantity() : 0;
        int after = before + quantity;
        lockedProduct.setStockQuantity(after);
        Product saved = productRepository.save(lockedProduct);

        recordMovement(
                saved,
                order,
                MovementType.STOCK_RESTORED,
                quantity,
                before,
                after,
                reason != null ? reason : "Restored on cancellation of order " + order.getOrderNumber()
        );
        return saved;
    }

    @Transactional
    public ProductResponse replenishStock(Long productId, ReplenishStockRequest request) {
        Product lockedProduct = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        int before = lockedProduct.getStockQuantity() != null ? lockedProduct.getStockQuantity() : 0;
        int added = request.quantityToAdd();
        int after = before + added;
        lockedProduct.setStockQuantity(after);
        Product saved = productRepository.save(lockedProduct);

        String auditReason = (request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim()
                : "Retailer stock replenishment (+" + added + ")";

        recordMovement(saved, null, MovementType.STOCK_REPLENISHED, added, before, after, auditReason);
        return productService.toProductResponse(saved);
    }

    @Transactional
    public ProductResponse adjustStock(Long productId, AdjustStockRequest request) {
        Product lockedProduct = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        int before = lockedProduct.getStockQuantity() != null ? lockedProduct.getStockQuantity() : 0;
        int after = request.newStockQuantity();
        int delta = after - before;

        if (delta == 0) {
            throw new IllegalArgumentException("New stock quantity equals current stock (" + before + ")");
        }

        lockedProduct.setStockQuantity(after);
        Product saved = productRepository.save(lockedProduct);

        recordMovement(
                saved,
                null,
                MovementType.STOCK_ADJUSTED,
                delta,
                before,
                after,
                request.reason().trim()
        );
        return productService.toProductResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> getLowStockProducts() {
        return productRepository.findLowStockProducts().stream()
                .map(productService::toProductResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InventoryMovementResponse> getMovementsForProduct(Long productId) {
        return movementRepository.findByProductIdWithDetails(productId).stream()
                .map(this::toMovementResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<InventoryMovementResponse> getAllMovements(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        return movementRepository.findAllWithDetails(PageRequest.of(safePage, safeSize))
                .map(this::toMovementResponse);
    }

    private void recordMovement(
            Product product,
            Order order,
            MovementType type,
            int quantityChange,
            int stockBefore,
            int stockAfter,
            String reason) {
        InventoryMovement movement = new InventoryMovement();
        movement.setProduct(product);
        movement.setOrder(order);
        movement.setMovementType(type);
        movement.setQuantityChange(quantityChange);
        movement.setStockBefore(stockBefore);
        movement.setStockAfter(stockAfter);
        movement.setReason(reason);
        movementRepository.save(movement);
    }

    private InventoryMovementResponse toMovementResponse(InventoryMovement m) {
        return new InventoryMovementResponse(
                m.getId(),
                m.getProduct().getId(),
                m.getProduct().getName(),
                m.getOrder() != null ? m.getOrder().getId() : null,
                m.getOrder() != null ? m.getOrder().getOrderNumber() : null,
                m.getMovementType().name(),
                m.getQuantityChange(),
                m.getStockBefore(),
                m.getStockAfter(),
                m.getReason(),
                m.getCreatedAt()
        );
    }
}