package com.quickcart.service;

import com.quickcart.dto.OrderDtos.OrderResponse;
import com.quickcart.dto.ProductDtos.ProductResponse;
import com.quickcart.dto.ReportDtos.BestSellingProduct;
import com.quickcart.dto.ReportDtos.CategorySalesSummary;
import com.quickcart.dto.ReportDtos.DailySalesPoint;
import com.quickcart.dto.ReportDtos.DashboardSummaryResponse;
import com.quickcart.dto.ReportDtos.SalesAndInventoryReportResponse;
import com.quickcart.entity.Category;
import com.quickcart.entity.Order;
import com.quickcart.entity.OrderItem;
import com.quickcart.entity.OrderStatus;
import com.quickcart.entity.Product;
import com.quickcart.entity.Role;
import com.quickcart.entity.User;
import com.quickcart.repository.CategoryRepository;
import com.quickcart.repository.OrderRepository;
import com.quickcart.repository.ProductRepository;
import com.quickcart.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final OrderService orderService;
    private final ProductService productService;

    public ReportService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CategoryRepository categoryRepository,
            OrderService orderService,
            ProductService productService) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.orderService = orderService;
        this.productService = productService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getDashboardSummary() {
        List<Order> allOrders = orderRepository.findAllWithItemsAndUserOrderByCreatedAtDesc();
        List<Product> allProducts = productRepository.findAllWithCategoryOrderByCreatedAtDesc();
        List<User> allUsers = userRepository.findAllByOrderByCreatedAtDesc();

        List<Order> validOrders = allOrders.stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED)
                .toList();

        BigDecimal totalSales = validOrders.stream()
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long totalOrders = allOrders.size();
        long cancelledOrders = allOrders.stream()
                .filter(o -> o.getStatus() == OrderStatus.CANCELLED)
                .count();
        long activeOrders = allOrders.stream()
                .filter(o -> o.getStatus() == OrderStatus.PLACED
                          || o.getStatus() == OrderStatus.CONFIRMED
                          || o.getStatus() == OrderStatus.SHIPPED)
                .count();

        BigDecimal avgOrderValue = validOrders.isEmpty()
                ? BigDecimal.ZERO
                : totalSales.divide(BigDecimal.valueOf(validOrders.size()), 2, RoundingMode.HALF_UP);

        long totalCustomers = allUsers.stream()
                .filter(u -> u.getRole() == Role.CUSTOMER)
                .count();

        List<Product> activeProducts = allProducts.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .toList();

        List<ProductResponse> lowStockList = activeProducts.stream()
                .filter(p -> {
                    int stock = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
                    int threshold = p.getLowStockThreshold() != null ? p.getLowStockThreshold() : 5;
                    return stock <= threshold;
                })
                .sorted(Comparator.comparingInt(p -> p.getStockQuantity() != null ? p.getStockQuantity() : 0))
                .map(productService::toProductResponse)
                .toList();

        long outOfStockCount = activeProducts.stream()
                .filter(p -> (p.getStockQuantity() != null ? p.getStockQuantity() : 0) == 0)
                .count();

        BigDecimal totalInventoryValue = activeProducts.stream()
                .map(p -> p.getPrice().multiply(BigDecimal.valueOf(
                        p.getStockQuantity() != null ? p.getStockQuantity() : 0)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Long> ordersByStatus = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            long count = allOrders.stream().filter(o -> o.getStatus() == status).count();
            ordersByStatus.put(status.name(), count);
        }

        List<DailySalesPoint> dailyTrend = buildDailySalesTrend(allOrders, 7);
        List<BestSellingProduct> topProducts = buildBestSellingProducts(validOrders, allProducts, 5);

        List<OrderResponse> recentOrders = orderService.getAllOrdersForAdmin().stream()
                .limit(5)
                .toList();

        return new DashboardSummaryResponse(
                totalSales,
                totalOrders,
                activeOrders,
                cancelledOrders,
                avgOrderValue,
                totalCustomers,
                activeProducts.size(),
                lowStockList.size(),
                outOfStockCount,
                totalInventoryValue,
                ordersByStatus,
                dailyTrend,
                topProducts,
                lowStockList,
                recentOrders
        );
    }

    @Transactional(readOnly = true)
    public SalesAndInventoryReportResponse getSalesAndInventoryReport(int days) {
        int safeDays = Math.min(Math.max(1, days), 365);
        LocalDateTime cutoff = LocalDate.now().minusDays(safeDays - 1L).atStartOfDay();

        List<Order> allOrders = orderRepository.findAllWithItemsAndUserOrderByCreatedAtDesc();
        List<Product> allProducts = productRepository.findAllWithCategoryOrderByCreatedAtDesc();
        List<Category> allCategories = categoryRepository.findAll();

        List<Order> periodOrders = allOrders.stream()
                .filter(o -> !o.getCreatedAt().isBefore(cutoff))
                .toList();

        List<Order> validPeriodOrders = periodOrders.stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED)
                .toList();

        long periodCancelledCount = periodOrders.stream()
                .filter(o -> o.getStatus() == OrderStatus.CANCELLED)
                .count();

        BigDecimal periodRevenue = validPeriodOrders.stream()
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal avgOrderValue = validPeriodOrders.isEmpty()
                ? BigDecimal.ZERO
                : periodRevenue.divide(BigDecimal.valueOf(validPeriodOrders.size()), 2, RoundingMode.HALF_UP);

        List<DailySalesPoint> dailySales = buildDailySalesTrend(periodOrders, Math.min(safeDays, 30));
        List<BestSellingProduct> bestSellers = buildBestSellingProducts(validPeriodOrders, allProducts, 10);
        List<CategorySalesSummary> categoryBreakdown =
                buildCategoryBreakdown(validPeriodOrders, allProducts, allCategories);

        List<Product> activeProducts = allProducts.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .toList();

        long totalUnitsInStock = activeProducts.stream()
                .mapToLong(p -> p.getStockQuantity() != null ? p.getStockQuantity() : 0)
                .sum();

        BigDecimal totalInventoryRetailValue = activeProducts.stream()
                .map(p -> p.getPrice().multiply(BigDecimal.valueOf(
                        p.getStockQuantity() != null ? p.getStockQuantity() : 0)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long lowStockCount = activeProducts.stream()
                .filter(p -> {
                    int stock = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
                    int threshold = p.getLowStockThreshold() != null ? p.getLowStockThreshold() : 5;
                    return stock <= threshold;
                })
                .count();

        long outOfStockCount = activeProducts.stream()
                .filter(p -> (p.getStockQuantity() != null ? p.getStockQuantity() : 0) == 0)
                .count();

        return new SalesAndInventoryReportResponse(
                safeDays,
                periodRevenue,
                validPeriodOrders.size(),
                periodCancelledCount,
                avgOrderValue,
                dailySales,
                bestSellers,
                categoryBreakdown,
                totalUnitsInStock,
                totalInventoryRetailValue,
                lowStockCount,
                outOfStockCount
        );
    }

    private List<DailySalesPoint> buildDailySalesTrend(List<Order> orders, int numDays) {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(numDays - 1L);

        Map<LocalDate, Long> countByDate = new LinkedHashMap<>();
        Map<LocalDate, BigDecimal> revenueByDate = new LinkedHashMap<>();
        for (int i = 0; i < numDays; i++) {
            LocalDate d = start.plusDays(i);
            countByDate.put(d, 0L);
            revenueByDate.put(d, BigDecimal.ZERO);
        }

        for (Order o : orders) {
            if (o.getStatus() == OrderStatus.CANCELLED) continue;
            LocalDate orderDate = o.getCreatedAt().toLocalDate();
            if (revenueByDate.containsKey(orderDate)) {
                countByDate.put(orderDate, countByDate.get(orderDate) + 1);
                revenueByDate.put(orderDate, revenueByDate.get(orderDate).add(o.getTotalAmount()));
            }
        }

        return revenueByDate.keySet().stream()
                .map(d -> new DailySalesPoint(d.toString(), countByDate.get(d), revenueByDate.get(d)))
                .toList();
    }

    private List<BestSellingProduct> buildBestSellingProducts(
            List<Order> validOrders,
            List<Product> allProducts,
            int limit) {
        Map<Long, Product> productMap = new HashMap<>();
        for (Product p : allProducts) {
            productMap.put(p.getId(), p);
        }

        Map<Long, Long> unitsByProduct = new HashMap<>();
        Map<Long, BigDecimal> revenueByProduct = new HashMap<>();
        Map<Long, String> nameByProduct = new HashMap<>();

        for (Order o : validOrders) {
            for (OrderItem item : o.getItems()) {
                Long pid = item.getProduct().getId();
                unitsByProduct.merge(pid, item.getQuantity().longValue(), Long::sum);
                revenueByProduct.merge(pid, item.getSubtotal(), BigDecimal::add);
                nameByProduct.putIfAbsent(pid, item.getProductName());
            }
        }

        return unitsByProduct.entrySet().stream()
                .map(entry -> {
                    Long pid = entry.getKey();
                    Product prod = productMap.get(pid);
                    String catName = prod != null ? prod.getCategory().getName() : "General";
                    int stock = prod != null && prod.getStockQuantity() != null ? prod.getStockQuantity() : 0;
                    String name = prod != null ? prod.getName() : nameByProduct.get(pid);
                    return new BestSellingProduct(
                            pid,
                            name,
                            catName,
                            entry.getValue(),
                            revenueByProduct.getOrDefault(pid, BigDecimal.ZERO),
                            stock
                    );
                })
                .sorted(Comparator.comparingLong(BestSellingProduct::unitsSold).reversed()
                        .thenComparing(BestSellingProduct::totalRevenue, Comparator.reverseOrder()))
                .limit(limit)
                .toList();
    }

    private List<CategorySalesSummary> buildCategoryBreakdown(
            List<Order> validOrders,
            List<Product> allProducts,
            List<Category> allCategories) {
        Map<Long, Long> unitsByCat = new HashMap<>();
        Map<Long, BigDecimal> revenueByCat = new HashMap<>();

        for (Order o : validOrders) {
            for (OrderItem item : o.getItems()) {
                Long catId = item.getProduct().getCategory().getId();
                unitsByCat.merge(catId, item.getQuantity().longValue(), Long::sum);
                revenueByCat.merge(catId, item.getSubtotal(), BigDecimal::add);
            }
        }

        return allCategories.stream()
                .filter(c -> Boolean.TRUE.equals(c.getActive()))
                .map(c -> {
                    long activeCount = allProducts.stream()
                            .filter(p -> Boolean.TRUE.equals(p.getActive())
                                      && p.getCategory().getId().equals(c.getId()))
                            .count();
                    return new CategorySalesSummary(
                            c.getId(),
                            c.getName(),
                            activeCount,
                            unitsByCat.getOrDefault(c.getId(), 0L),
                            revenueByCat.getOrDefault(c.getId(), BigDecimal.ZERO)
                    );
                })
                .sorted(Comparator.comparing(CategorySalesSummary::revenue, Comparator.reverseOrder()))
                .toList();
    }
}