package com.banklab.fdservice.controller;

import static com.banklab.fdservice.controller.SavingsAccountController.caller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.banklab.fdservice.dto.CreateFdAccountRequest;
import com.banklab.fdservice.dto.FdOpenRequestView;
import com.banklab.fdservice.dto.SavingsDtos.RejectRequest;
import com.banklab.fdservice.service.FdOpenRequestService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * A customer asks to open an FD (same body as POST /fd-accounts); a bank officer or admin approves it, which
 * books the FD, or rejects it. The customer may cancel a request that is still waiting.
 */
@RestController
@RequestMapping("/fd-open-requests")
@RequiredArgsConstructor
public class FdOpenRequestController {

    private final FdOpenRequestService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FdOpenRequestView submit(@Valid @RequestBody CreateFdAccountRequest request, Authentication auth) {
        return service.submit(caller(auth), request);
    }

    /** Staff: all requests (or ?status=PENDING_APPROVAL ...). A customer: their own. */
    @GetMapping
    public List<FdOpenRequestView> list(@RequestParam(required = false) String status, Authentication auth) {
        return service.list(caller(auth), status);
    }

    @PostMapping("/{id}/approve")
    public FdOpenRequestView approve(@PathVariable Long id, Authentication auth) {
        return service.approve(caller(auth), id);
    }

    @PostMapping("/{id}/reject")
    public FdOpenRequestView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request, Authentication auth) {
        return service.reject(caller(auth), id, request.reason());
    }

    @PostMapping("/{id}/cancel")
    public FdOpenRequestView cancel(@PathVariable Long id, Authentication auth) {
        return service.cancel(caller(auth), id);
    }
}
