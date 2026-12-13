package com.peakpass.service;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

@Component
public class RazorpaySignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";

    public boolean verifyPaymentSignature(
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            String keySecret
    ) {
        if (isBlank(razorpayOrderId) || isBlank(razorpayPaymentId)
                || isBlank(razorpaySignature) || isBlank(keySecret)) {
            return false;
        }
        String payload = razorpayOrderId + "|" + razorpayPaymentId;
        return matchesHmac(payload, razorpaySignature, keySecret);
    }

    public boolean verifyWebhookSignature(
            String rawPayload,
            String webhookSignature,
            String webhookSecret
    ) {
        if (isBlank(rawPayload) || isBlank(webhookSignature) || isBlank(webhookSecret)) {
            return false;
        }
        return matchesHmac(rawPayload, webhookSignature, webhookSecret);
    }

    public String computeHmacHex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec secretKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(secretKey);
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    public String sha256Hex(String data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute SHA-256 hash", ex);
        }
    }

    private boolean matchesHmac(String payload, String providedSignature, String secret) {
        String expected = computeHmacHex(payload, secret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSignature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
