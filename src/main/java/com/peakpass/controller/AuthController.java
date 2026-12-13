package com.peakpass.controller;

import com.peakpass.dto.AuthResponse;
import com.peakpass.dto.LoginRequest;
import com.peakpass.dto.RegisterRequest;
import com.peakpass.dto.SendVerificationEmailResponse;
import com.peakpass.dto.UserResponse;
import com.peakpass.dto.VerifyEmailOtpRequest;
import com.peakpass.dto.VerifyEmailResponse;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.AuthService;
import com.peakpass.service.EmailVerificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(authService.currentUser(principal.userId()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(authService.refreshSession(principal.userId()));
    }

    @PostMapping("/email-verification/send-otp")
    public ResponseEntity<SendVerificationEmailResponse> sendVerificationOtp(
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(emailVerificationService.sendOtp(principal.userId()));
    }

    @PostMapping("/email-verification/verify-otp")
    public ResponseEntity<VerifyEmailResponse> verifyEmailOtp(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @Valid @RequestBody VerifyEmailOtpRequest request) {
        return ResponseEntity.ok(emailVerificationService.verifyOtp(principal.userId(), request.otp()));
    }
}
