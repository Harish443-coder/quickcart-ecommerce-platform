package com.quickcart.dto;

import com.quickcart.dto.OrderDtos.OrderResponse;
import com.quickcart.dto.ProductDtos.ProductResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class ReportDtos {

    private ReportDtos() {}

    public record DailySalesPoint(
            String date,
            long orderCount,
            BigDecimal revenue
    ) {}

    public record BestSellingProduct(
            Long productId,
            String productName,
            String categoryName,
            long unitsSold,
            BigDecimal totalRevenue,
            int currentStock
    ) {}

    public record CategorySalesSummary(
            Long categoryId,
            String categoryName,
            long activeProducts,
            long unitsSold,
            BigDecimal revenue
    ) {}

    public record DashboardSummaryResponse(
            BigDecimal totalSales,
            long totalOrders,
            long activeOrders,
            long cancelledOrders,
            BigDecimal averageOrderValue,
            long totalCustomers,
            long totalActiveProducts,
            long lowStockCount,
            long outOfStockCount,
            BigDecimal totalInventoryValue,
            Map<String, Long> ordersByStatus,
            List<DailySalesPoint> dailySalesTrend,
            List<BestSellingProduct> topSellingProducts,
            List<ProductResponse> lowStockProducts,
            List<OrderResponse> recentOrders
    ) {}

    public record SalesAndInventoryReportResponse(
            int daysAnalyzed,
            BigDecimal periodRevenue,
            long periodOrderCount,
            long periodCancelledCount,
            BigDecimal averageOrderValue,
            List<DailySalesPoint> dailySales,
            List<BestSellingProduct> bestSellingProducts,
            List<CategorySalesSummary> categoryBreakdown,
            long totalUnitsInStock,
            BigDecimal totalInventoryRetailValue,
            long lowStockProductCount,
            long outOfStockProductCount
    ) {}
}