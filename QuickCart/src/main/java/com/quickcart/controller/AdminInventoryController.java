package com.quickcart.controller;

import com.quickcart.dto.InventoryDtos.AdjustStockRequest;
import com.quickcart.dto.InventoryDtos.InventoryMovementResponse;
import com.quickcart.dto.InventoryDtos.ReplenishStockRequest;
import com.quickcart.dto.ProductDtos.ProductResponse;
import com.quickcart.service.InventoryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/inventory")
@PreAuthorize("hasRole('ADMIN')")
public class AdminInventoryController {

    private final InventoryService inventoryService;

    public AdminInventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/low-stock")
    public ResponseEntity<List<ProductResponse>> getLowStockProducts() {
        return ResponseEntity.ok(inventoryService.getLowStockProducts());
    }

    @GetMapping("/movements")
    public ResponseEntity<Page<InventoryMovementResponse>> getAllMovements(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(inventoryService.getAllMovements(page, size));
    }

    @GetMapping("/products/{productId}/movements")
    public ResponseEntity<List<InventoryMovementResponse>> getMovementsForProduct(
            @PathVariable Long productId) {
        return ResponseEntity.ok(inventoryService.getMovementsForProduct(productId));
    }

    @PostMapping("/products/{productId}/replenish")
    public ResponseEntity<ProductResponse> replenishStock(
            @PathVariable Long productId,
            @Valid @RequestBody ReplenishStockRequest request) {
        return ResponseEntity.ok(inventoryService.replenishStock(productId, request));
    }

    @PostMapping("/products/{productId}/adjust")
    public ResponseEntity<ProductResponse> adjustStock(
            @PathVariable Long productId,
            @Valid @RequestBody AdjustStockRequest request) {
        return ResponseEntity.ok(inventoryService.adjustStock(productId, request));
    }
}