package com.peakpass.dto;

import com.peakpass.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        String email,

        @NotBlank(message = "Password is required")
        String password,

        UserRole expectedRole
) {
    public LoginRequest(String email, String password) {
        this(email, password, null);
    }
}
