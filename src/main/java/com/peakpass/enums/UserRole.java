package com.peakpass.enums;

public enum UserRole {
    USER,
    HOST,
    ADMIN;

    public static UserRole fromClaim(String rawRole) {
        if (rawRole == null || rawRole.isBlank() || "CUSTOMER".equalsIgnoreCase(rawRole)) {
            return USER;
        }
        return UserRole.valueOf(rawRole.trim().toUpperCase());
    }
}
