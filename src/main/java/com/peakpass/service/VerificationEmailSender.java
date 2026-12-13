package com.peakpass.service;

public interface VerificationEmailSender {

    void assertConfigured();

    void sendVerificationOtpEmail(String recipientEmail, String recipientName, String otpCode, long ttlMinutes);
}
