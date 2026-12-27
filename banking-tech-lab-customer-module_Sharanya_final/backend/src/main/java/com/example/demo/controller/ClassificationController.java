package com.example.demo.controller;

import com.example.demo.dto.ClassificationDto;
import com.example.demo.dto.ClassificationRequest;
import com.example.demo.service.ClassificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** /api/classification: global reference data. Read: any authenticated role. Write: ADMIN. */
@RestController
@RequestMapping("/api/classification")
public class ClassificationController {

    private final ClassificationService service;

    public ClassificationController(ClassificationService service) {
        this.service = service;
    }

    @GetMapping
    public List<ClassificationDto> list(@RequestParam(required = false) String type) {
        return service.list(type);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<ClassificationDto> add(@Valid @RequestBody ClassificationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(request));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public ClassificationDto update(@PathVariable Long id, @Valid @RequestBody ClassificationRequest request) {
        return service.update(id, request);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
