package com.example.app.application.controller;

import com.example.app.application.service.AccountService;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.response.AccountResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/account")
public class AccountController {

    private final AccountService accountService;

    @PostMapping
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest accountRequest) {
        String username = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(accountService.createAccount(accountRequest, username));
    }

    @GetMapping("/{identifier}")
    public ResponseEntity<AccountResponse> get(@PathVariable String identifier) {
        String username = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(accountService.getAccount(identifier, username));
    }

    @PutMapping("/{identifier}")
    public ResponseEntity<AccountResponse> update(
            @PathVariable String identifier, @Valid @RequestBody AccountRequest accountRequest) {
        String username = IdentityContextUtils.requireAuthenticatedUsername();
        return ResponseEntity.ok(accountService.updateAccountDetails(identifier, accountRequest, username));
    }

    @DeleteMapping("/{identifier}")
    public ResponseEntity<Void> deactivate(@PathVariable String identifier) {
        String username = IdentityContextUtils.requireAuthenticatedUsername();
        accountService.deactivateAccount(identifier, username);
        return ResponseEntity.ok().build();
    }
}
