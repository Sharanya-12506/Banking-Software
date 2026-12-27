package com.example.demo.controller;

import com.example.demo.dto.CustomerCategoryDto;
import com.example.demo.repository.CustomerCategoryRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** GET /api/customer-category: the category lookup used by the officer UI and by Product &amp; Pricing. Any authenticated role. */
@RestController
@RequestMapping("/api/customer-category")
public class CustomerCategoryController {

    private final CustomerCategoryRepository repository;

    public CustomerCategoryController(CustomerCategoryRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<CustomerCategoryDto> list() {
        return repository.findAll().stream().map(c -> {
            CustomerCategoryDto d = new CustomerCategoryDto();
            d.setCode(c.getCustCategoryCode());
            d.setName(c.getCustCategoryName());
            d.setRateAdjustment(c.getCustCategoryRateAdj());
            return d;
        }).toList();
    }
}
