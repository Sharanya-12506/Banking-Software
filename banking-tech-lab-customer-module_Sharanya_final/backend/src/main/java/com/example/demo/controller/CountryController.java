package com.example.demo.controller;

import com.example.demo.util.CountryCatalog;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** GET /api/countries: the country dropdown (full names) and the currency each country's accounts use. Any authenticated role. */
@RestController
@RequestMapping("/api/countries")
public class CountryController {

    public record Country(String name, String currencyCode) {
    }

    @GetMapping
    public List<Country> list() {
        return CountryCatalog.all().entrySet().stream().map(e -> new Country(e.getKey(), e.getValue())).toList();
    }
}
