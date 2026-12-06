package com.quickcart.service;

import com.quickcart.dto.ProductDtos.CategoryRequest;
import com.quickcart.dto.ProductDtos.CategoryResponse;
import com.quickcart.dto.ProductDtos.CreateProductRequest;
import com.quickcart.dto.ProductDtos.ProductResponse;
import com.quickcart.dto.ProductDtos.UpdateProductRequest;
import com.quickcart.entity.Category;
import com.quickcart.entity.InventoryMovement;
import com.quickcart.entity.MovementType;
import com.quickcart.entity.Product;
import com.quickcart.exception.ResourceNotFoundException;
import com.quickcart.repository.CategoryRepository;
import com.quickcart.repository.InventoryMovementRepository;
import com.quickcart.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("createdAt", "price", "name", "stockQuantity");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryMovementRepository movementRepository;

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            InventoryMovementRepository movementRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.movementRepository = movementRepository;
    }

    // --- Categories ---
    @Transactional(readOnly = true)
    public List<CategoryResponse> getAllCategories() {
        return categoryRepository.findAll().stream()
                .filter(c -> Boolean.TRUE.equals(c.getActive()))
                .sorted(Comparator.comparing(Category::getName, String.CASE_INSENSITIVE_ORDER))
                .map(this::toCategoryResponse)
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String cleanName = request.name().trim();
        boolean duplicate = categoryRepository.findAll().stream()
                .anyMatch(c -> c.getName().equalsIgnoreCase(cleanName));
        if (duplicate) {
            throw new IllegalArgumentException("Category already exists: " + cleanName);
        }

        Category category = new Category();
        category.setName(cleanName);
        category.setDescription(request.description() != null ? request.description().trim() : null);
        category.setActive(true);

        return toCategoryResponse(categoryRepository.save(category));
    }

    // --- Customer Catalog Search & Details ---
    @Transactional(readOnly = true)
    public Page<ProductResponse> searchProducts(
            Long categoryId,
            String keyword,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            boolean inStockOnly,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("Minimum price cannot exceed maximum price");
        }

        String cleanKeyword = (keyword != null && !keyword.isBlank()) ? keyword.trim() : null;
        String safeSortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, safeSortField));

        return productRepository
                .searchActiveProducts(categoryId, cleanKeyword, minPrice, maxPrice, inStockOnly, pageable)
                .map(this::toProductResponse);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findByIdWithCategory(id)
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        return toProductResponse(product);
    }

    @Transactional(readOnly = true)
    public Product findActiveEntityById(Long id) {
        return productRepository.findById(id)
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
    }

    // --- Admin Product Management ---
    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProductsForAdmin() {
        return productRepository.findAllWithCategoryOrderByCreatedAtDesc()
                .stream()
                .map(this::toProductResponse)
                .toList();
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + request.categoryId()));

        int initialStock = request.stockQuantity() != null ? request.stockQuantity() : 0;
        int threshold = request.lowStockThreshold() != null ? request.lowStockThreshold() : 5;

        Product product = new Product();
        product.setCategory(category);
        product.setName(request.name().trim());
        product.setDescription(request.description() != null ? request.description().trim() : null);
        product.setPrice(request.price());
        product.setStockQuantity(initialStock);
        product.setLowStockThreshold(threshold);
        product.setImageUrl(request.imageUrl() != null && !request.imageUrl().isBlank()
                ? request.imageUrl().trim()
                : null);
        product.setActive(true);

        Product saved = productRepository.save(product);

        if (initialStock > 0) {
            InventoryMovement movement = new InventoryMovement();
            movement.setProduct(saved);
            movement.setMovementType(MovementType.STOCK_RECEIVED);
            movement.setQuantityChange(initialStock);
            movement.setStockBefore(0);
            movement.setStockAfter(initialStock);
            movement.setReason("Initial stock received on product creation");
            movementRepository.save(movement);
        }

        return toProductResponse(saved);
    }

    @Transactional
    public ProductResponse updateProduct(Long id, UpdateProductRequest request) {
        Product product = productRepository.findByIdWithCategory(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));

        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + request.categoryId()));

        product.setCategory(category);
        product.setName(request.name().trim());
        product.setDescription(request.description() != null ? request.description().trim() : null);
        product.setPrice(request.price());
        if (request.lowStockThreshold() != null) {
            product.setLowStockThreshold(request.lowStockThreshold());
        }
        product.setImageUrl(request.imageUrl() != null && !request.imageUrl().isBlank()
                ? request.imageUrl().trim()
                : null);
        if (request.active() != null) {
            product.setActive(request.active());
        }

        return toProductResponse(productRepository.save(product));
    }

    @Transactional
    public void deactivateProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        product.setActive(false);
        productRepository.save(product);
    }

    public ProductResponse toProductResponse(Product p) {
        int stock = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
        int threshold = p.getLowStockThreshold() != null ? p.getLowStockThreshold() : 5;
        boolean inStock = stock > 0;
        boolean lowStock = stock <= threshold;

        return new ProductResponse(
                p.getId(),
                p.getCategory().getId(),
                p.getCategory().getName(),
                p.getName(),
                p.getDescription(),
                p.getPrice(),
                stock,
                threshold,
                inStock,
                lowStock,
                Boolean.TRUE.equals(p.getActive()),
                p.getImageUrl(),
                p.getCreatedAt(),
                p.getUpdatedAt()
        );
    }

    private CategoryResponse toCategoryResponse(Category c) {
        long count = productRepository.countByCategoryIdAndActiveTrue(c.getId());
        return new CategoryResponse(
                c.getId(),
                c.getName(),
                c.getDescription(),
                Boolean.TRUE.equals(c.getActive()),
                count
        );
    }
}