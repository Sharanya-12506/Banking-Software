package com.banklab.calculator.controller;

import com.banklab.calculator.dto.CategoryListResponse;
import com.banklab.calculator.dto.FdCalculationRequest;
import com.banklab.calculator.dto.FdCalculationResponse;
import com.banklab.calculator.dto.FdReportResponse;
import com.banklab.calculator.dto.ProductInfo;
import com.banklab.calculator.service.FdCalculationService;
import com.banklab.calculator.service.FdReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The FD Calculator API used by the Angular page (Labs L6, L10, L11).
 * Calculating is open to guests and every role. A signed-in CUSTOMER's categories come from their profile;
 * everyone else ticks categories on the page (REQUEST mode). Profile categories and the saved CSV report
 * stay CUSTOMER-only.
 *
 * The token is taken from the request's Authorization header. Swagger sends it
 * from the "Authorize" button (see OpenApiConfig), so it is not shown as a
 * separate header box on each operation.
 */
@RestController
@RequestMapping("/api/fd")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "FD Calculator", description = "Maturity calculator (Lab L6, L10, L11)")
public class FdController {

    private final FdCalculationService calculator;
    private final FdReportService reports;

    public FdController(FdCalculationService calculator, FdReportService reports) {
        this.calculator = calculator;
        this.reports = reports;
    }

    @GetMapping("/categories")
    @Operation(summary = "Customer categories with their add-on %, and the cap")
    public CategoryListResponse categories(@RequestParam(required = false) String productCode,
                                           Authentication authentication,
                                           HttpServletRequest request) {
        return calculator.categories(productCode, token(request), isCustomer(authentication));
    }

    @GetMapping("/products")
    @Operation(summary = "ACTIVE fixed-deposit products from product-service")
    public List<ProductInfo> products(HttpServletRequest request) {
        return calculator.activeProducts(token(request));
    }

    @GetMapping("/my-categories")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Categories of the logged-in customer")
    public List<String> myCategories(Authentication authentication, HttpServletRequest request) {
        return calculator.myCategories(authentication.getName(), token(request));
    }

    @PostMapping("/calculate")
    @Operation(summary = "Calculate maturity amount, effective rate and interest (Lab L6 3.1)")
    public FdCalculationResponse calculate(@Valid @RequestBody FdCalculationRequest request,
                                           Authentication authentication,
                                           HttpServletRequest httpRequest) {
        // only a signed-in customer has profile categories; guests, admins and officers use the ticked ones
        String customer = isCustomer(authentication) ? authentication.getName() : null;
        return calculator.calculate(request, customer, token(httpRequest));
    }

    @PostMapping("/report")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Calculate and add the result as a row to the user's CSV report (Lab L11)")
    public FdReportResponse addToReport(@Valid @RequestBody FdCalculationRequest request,
                                        Authentication authentication,
                                        HttpServletRequest httpRequest) {
        String user = authentication.getName();
        FdCalculationResponse calc = calculator.calculate(request, user, token(httpRequest));
        return new FdReportResponse(calc, reports.append(user, calc));
    }

    @GetMapping("/report/download")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Download the logged-in user's CSV report")
    public ResponseEntity<byte[]> download(Authentication authentication) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("fd_report.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(reports.download(authentication.getName()));
    }

    /** True for a request carrying a valid CUSTOMER token; false for guests (no or invalid token), admins and officers. */
    private static boolean isCustomer(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.getAuthorities().stream().anyMatch(a -> "ROLE_CUSTOMER".equals(a.getAuthority()));
    }

    /** The raw JWT from "Authorization: Bearer <token>" (the Bearer prefix is optional). */
    private static String token(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null) {
            return "";
        }
        return header.startsWith("Bearer ") ? header.substring(7) : header;
    }
}
