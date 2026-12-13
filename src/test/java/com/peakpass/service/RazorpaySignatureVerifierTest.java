package com.peakpass.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RazorpaySignatureVerifierTest {

    private final RazorpaySignatureVerifier verifier = new RazorpaySignatureVerifier();

    @Test
    void verifyPaymentSignature_acceptsValidHmacAndRejectsTampered() {
        String secret = "test_secret_123";
        String orderId = "order_ABC123";
        String paymentId = "pay_XYZ789";
        String validSig = verifier.computeHmacHex(orderId + "|" + paymentId, secret);

        assertTrue(verifier.verifyPaymentSignature(orderId, paymentId, validSig, secret));
        assertFalse(verifier.verifyPaymentSignature(orderId, "pay_TAMPERED", validSig, secret));
        assertFalse(verifier.verifyPaymentSignature(orderId, paymentId, "deadbeef", secret));
        assertFalse(verifier.verifyPaymentSignature(orderId, paymentId, validSig, ""));
    }

    @Test
    void verifyWebhookSignature_acceptsValidRawBodyHmacAndRejectsTampered() {
        String webhookSecret = "whsec_test_999";
        String rawPayload = "{\"event\":\"payment.captured\",\"payload\":{}}";
        String validSig = verifier.computeHmacHex(rawPayload, webhookSecret);

        assertTrue(verifier.verifyWebhookSignature(rawPayload, validSig, webhookSecret));
        assertFalse(verifier.verifyWebhookSignature(rawPayload + " ", validSig, webhookSecret));
        assertFalse(verifier.verifyWebhookSignature(rawPayload, "invalid", webhookSecret));
    }
}
