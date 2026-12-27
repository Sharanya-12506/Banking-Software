package com.banklab.fdservice.controller;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.banklab.fdservice.security.FdAccountAccess;
import com.banklab.fdservice.service.ReportService;
import com.banklab.fdservice.service.ReportService.PortfolioLine;
import com.banklab.fdservice.service.ReportService.ProductSummary;

import lombok.RequiredArgsConstructor;

/**
 * Lab L21 reports. The summary is staff-only (the security rule). The portfolio is scoped
 * here: a customer always gets their own CUST_ID, whatever they ask for.
 */
@RestController
@RequestMapping("/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reports;
    private final FdAccountAccess access;

    /** FD status summary per product. ?format=csv downloads the same rows as a file. */
    @GetMapping("/fd-summary")
    public ResponseEntity<?> fdSummary(@RequestParam(required = false) String format) {
        List<ProductSummary> rows = reports.fdSummary();
        if ("csv".equalsIgnoreCase(format)) {
            return csv(reports.summaryCsv(rows), "fd-summary.csv");
        }
        return ResponseEntity.ok(rows);
    }

    /** One customer's FDs. Staff pass ?custId=...; a customer sees only their own. */
    @GetMapping("/customer-portfolio")
    public ResponseEntity<?> customerPortfolio(@RequestParam(required = false) String custId,
            @RequestParam(required = false) String format) {
        String scoped = access.scopeSearch(custId);
        if (scoped == null || scoped.isBlank()) {
            return ResponseEntity.badRequest().body(new com.banklab.fdservice.dto.ErrorResponse(
                    "CUST_ID_REQUIRED", "Give the customer ID to report on."));
        }
        List<PortfolioLine> rows = reports.portfolio(scoped);
        if ("csv".equalsIgnoreCase(format)) {
            return csv(reports.portfolioCsv(rows), "customer-portfolio.csv");
        }
        return ResponseEntity.ok(rows);
    }

    private static ResponseEntity<String> csv(String body, String fileName) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .body(body);
    }
}
