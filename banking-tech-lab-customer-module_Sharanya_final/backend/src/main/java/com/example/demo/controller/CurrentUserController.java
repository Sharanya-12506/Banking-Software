package com.example.demo.controller;

import com.example.demo.dto.CurrentUserDto;
import com.example.demo.entity.AuthUser;
import com.example.demo.repository.AuthUserRepository;
import com.example.demo.security.CurrentUserContext;
import com.example.demo.service.CustomerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/auth/me: identity of the caller, resolved entirely from the JWT. custId is null until a customer profile exists. */
@RestController
@RequestMapping("/api/auth")
public class CurrentUserController {

    private final CurrentUserContext currentUserContext;
    private final AuthUserRepository authUserRepository;
    private final CustomerService customerService;

    public CurrentUserController(CurrentUserContext currentUserContext,
                                 AuthUserRepository authUserRepository,
                                 CustomerService customerService) {
        this.currentUserContext = currentUserContext;
        this.authUserRepository = authUserRepository;
        this.customerService = customerService;
    }

    @GetMapping("/me")
    public ResponseEntity<CurrentUserDto> me() {
        String username = currentUserContext.getCurrentUsername().orElse(null);
        AuthUser user = username == null ? null : authUserRepository.findByUsrUsername(username).orElse(null);
        if (user == null) {
            return ResponseEntity.status(401).build();
        }
        CurrentUserDto dto = new CurrentUserDto();
        dto.setUserId(user.getUsrId());
        dto.setUsername(user.getUsrUsername());
        dto.setRole(user.getUsrRole());
        dto.setCustId(customerService.resolveCustId(username).orElse(null));
        return ResponseEntity.ok(dto);
    }
}
