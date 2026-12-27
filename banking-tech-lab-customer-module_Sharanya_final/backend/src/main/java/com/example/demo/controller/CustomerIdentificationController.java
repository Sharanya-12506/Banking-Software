package com.example.demo.controller;

import com.example.demo.dto.CustomerIdentificationDto;
import com.example.demo.dto.CustomerIdentificationRequest;
import com.example.demo.service.CustomerIdentificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** /api/customer/{custId}/identification. Role rules per the swagger contract; row-level ownership is enforced in the service. */
@RestController
@RequestMapping("/api/customer/{custId}/identification")
public class CustomerIdentificationController {

    private final CustomerIdentificationService service;

    public CustomerIdentificationController(CustomerIdentificationService service) {
        this.service = service;
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @GetMapping
    public List<CustomerIdentificationDto> list(@PathVariable String custId, @RequestParam(defaultValue = "false") boolean unmask) {
        return service.list(custId, unmask);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PostMapping
    public ResponseEntity<CustomerIdentificationDto> add(@PathVariable String custId, @Valid @RequestBody CustomerIdentificationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(custId, request));
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @PutMapping("/{id}")
    public CustomerIdentificationDto update(@PathVariable String custId, @PathVariable Long id, @Valid @RequestBody CustomerIdentificationRequest request) {
        return service.update(custId, id, request);
    }

    @PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String custId, @PathVariable Long id) {
        service.delete(custId, id);
        return ResponseEntity.noContent().build();
    }
}
