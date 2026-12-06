package com.quickcart.controller;

import com.quickcart.dto.ReportDtos.DashboardSummaryResponse;
import com.quickcart.dto.ReportDtos.SalesAndInventoryReportResponse;
import com.quickcart.service.ReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportController {

    private final ReportService reportService;

    public AdminReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardSummaryResponse> getDashboardSummary() {
        return ResponseEntity.ok(reportService.getDashboardSummary());
    }

    @GetMapping("/sales-inventory")
    public ResponseEntity<SalesAndInventoryReportResponse> getSalesAndInventoryReport(
            @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(reportService.getSalesAndInventoryReport(days));
    }
}