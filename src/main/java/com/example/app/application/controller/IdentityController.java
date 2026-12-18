package com.example.app.application.controller;

import com.example.app.application.service.IdentityService;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.request.PasswordRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.model.response.LoginResponse;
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
@RequestMapping("/api/v1/auth")
public class IdentityController {

    private final IdentityService identityService;

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest loginRequest) {
        return ResponseEntity.ok(identityService.login(loginRequest));
    }

    @PostMapping("/signup")
    public ResponseEntity<IdentityResponse> signup(@Valid @RequestBody IdentityRequest identityRequest) {
        return ResponseEntity.ok(identityService.signup(identityRequest));
    }

    @GetMapping("/find/{userName}")
    public ResponseEntity<IdentityResponse> get(@PathVariable String userName) {
        return ResponseEntity.ok(identityService.getByUserName(userName));
    }

    @PutMapping("/update/{userName}")
    public ResponseEntity<IdentityResponse> update(
            @PathVariable String userName, @Valid @RequestBody UpdateIdentityRequest identityRequest) {
        return ResponseEntity.ok(identityService.updateAuthenticationDetails(userName, identityRequest));
    }

    @DeleteMapping("/deactivate/{userName}")
    public ResponseEntity<Void> deactivate(@PathVariable String userName) {
        identityService.deactivateAuthentication(userName);
        return ResponseEntity.accepted().build();
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordRequest passwordRequest) {
        identityService.changePassword(passwordRequest);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password/{userName}")
    public ResponseEntity<Void> resetPassword(@PathVariable String userName) {
        identityService.resetPassword(userName);
        return ResponseEntity.accepted().build();
    }
}
