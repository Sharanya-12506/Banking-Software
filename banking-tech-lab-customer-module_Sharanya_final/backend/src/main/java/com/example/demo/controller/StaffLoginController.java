package com.example.demo.controller;

import com.example.demo.service.StaffLoginService;
import com.example.demo.service.StaffLoginService.LoginOption;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Bank officers and admins linking an existing CUSTOMER login to a customer they are creating: search, check the
 * login's details against the customer's, and fix or close an abandoned login. Logins already linked to a customer
 * never appear and can't be changed. Request bodies carry email and phone, so nothing personal goes in a URL.
 */
@RestController
@RequestMapping("/api/staff/logins")
@PreAuthorize("hasAnyRole('BANK_OFFICER','ADMIN')")
public class StaffLoginController {

    private final StaffLoginService service;

    public StaffLoginController(StaffLoginService service) {
        this.service = service;
    }

    @GetMapping
    public List<LoginOption> search(@RequestParam(name = "q", defaultValue = "") String query) {
        return service.search(query);
    }

    @PostMapping("/{userId}/match")
    public Map<String, Object> match(@PathVariable Long userId, @RequestBody Map<String, String> body) {
        return service.match(userId, body.get("email"), body.get("phone"));
    }

    @PostMapping("/{userId}/email-code")
    public Map<String, String> sendEmailCode(@PathVariable Long userId, @RequestBody Map<String, String> body) {
        return service.sendEmailCode(userId, body.get("email"));
    }

    @PostMapping("/{userId}/contact")
    public LoginOption correct(@PathVariable Long userId, @RequestBody Map<String, String> body) {
        return service.correct(userId, body.get("email"), body.get("code"), body.get("phone"));
    }

    @PostMapping("/{userId}/close")
    public ResponseEntity<Void> close(@PathVariable Long userId, @RequestBody Map<String, String> body) {
        service.close(userId, body.get("reason"));
        return ResponseEntity.noContent().build();
    }
}
