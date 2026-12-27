package com.bank.product.controller;

import com.bank.product.dto.ProductFeeDtos.*;
import com.bank.product.dto.RecordPage;
import com.bank.product.exception.NotFoundException;
import com.bank.product.security.CatalogueGuard;
import com.bank.product.service.ProductFeeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController @RequestMapping("/api/product-fee") @RequiredArgsConstructor
public class ProductFeeController {
    private final ProductFeeService service;
    private final CatalogueGuard guard;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','BANK_OFFICER','SERVICE')")
    public RecordPage<ProductFeeResponse> list(@RequestParam(defaultValue = "50") int limit,
                                               @RequestParam(defaultValue = "0") int offset,
                                               @RequestParam(required = false, name = "PRODUCT_CODE") String productCode,
                                               @RequestParam(required = false, name = "AS_OF")
                                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.list(limit, offset, productCode, asOf);
    }

    @PostMapping @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    public ResponseEntity<ProductFeeResponse> create(@Valid @RequestBody ProductFeeRequest request, Authentication auth) {
        guard.requireDraftUnlessAdmin(request.productCode(), auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, auth.getName()));
    }

    @GetMapping("/{FEE_RATE_ID}")
    public ProductFeeResponse get(@PathVariable("FEE_RATE_ID") String id, Authentication auth) {
        ProductFeeResponse fee = service.get(id);
        if (!guard.visible(fee.productCode(), auth)) throw new NotFoundException("Product fee not found: " + id);
        return fee;
    }

    @PutMapping("/{FEE_RATE_ID}") @PreAuthorize("hasRole('ADMIN')")
    public ProductFeeResponse update(@PathVariable("FEE_RATE_ID") String id,
                                     @Valid @RequestBody ProductFeeRequest request, Authentication auth) {
        return service.update(id, request, auth.getName());
    }

    @DeleteMapping("/{FEE_RATE_ID}") @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable("FEE_RATE_ID") String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
