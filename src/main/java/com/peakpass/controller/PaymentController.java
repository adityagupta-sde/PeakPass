package com.peakpass.controller;

import com.peakpass.dto.CreatePaymentOrderRequest;
import com.peakpass.dto.PaymentOrderResponse;
import com.peakpass.dto.PaymentStatusResponse;
import com.peakpass.dto.PaymentVerificationResponse;
import com.peakpass.dto.VerifyPaymentRequest;
import com.peakpass.dto.WebhookAckResponse;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/orders")
    public ResponseEntity<PaymentOrderResponse> createOrder(
            @Valid @RequestBody CreatePaymentOrderRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long effectiveUserId = resolveActionUserId(principal, request.userId());
        CreatePaymentOrderRequest effectiveRequest = new CreatePaymentOrderRequest(request.reservationId(), effectiveUserId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createOrder(effectiveRequest, idempotencyKey));
    }

    @PostMapping("/verify")
    public ResponseEntity<PaymentVerificationResponse> verifyPayment(
            @Valid @RequestBody VerifyPaymentRequest request,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long effectiveUserId = resolveActionUserId(principal, request.userId());
        VerifyPaymentRequest effectiveRequest = new VerifyPaymentRequest(
                effectiveUserId,
                request.razorpayOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature()
        );
        return ResponseEntity.ok(paymentService.verifyPayment(effectiveRequest));
    }

    @PostMapping("/webhook")
    public ResponseEntity<WebhookAckResponse> handleWebhook(
            @RequestBody String rawPayload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        return ResponseEntity.ok(paymentService.handleWebhook(rawPayload, signature, eventId));
    }

    @GetMapping("/reservation/{reservationId}")
    public ResponseEntity<List<PaymentStatusResponse>> getPaymentsByReservation(
            @PathVariable String reservationId,
            @RequestParam(required = false) Long userId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long effectiveUserId = resolveReadUserId(principal, userId);
        return ResponseEntity.ok(paymentService.getPaymentsByReservation(reservationId, effectiveUserId));
    }

    @GetMapping("/{paymentId}")
    public ResponseEntity<PaymentStatusResponse> getPaymentById(
            @PathVariable Long paymentId,
            @RequestParam(required = false) Long userId,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long effectiveUserId = resolveReadUserId(principal, userId);
        return ResponseEntity.ok(paymentService.getPaymentById(paymentId, effectiveUserId));
    }

    private Long resolveActionUserId(PeakPassUserPrincipal principal, Long requestedUserId) {
        if (principal == null) {
            return requestedUserId;
        }
        if (principal.role() == UserRole.ADMIN && requestedUserId != null) {
            return requestedUserId;
        }
        if (requestedUserId != null && !principal.userId().equals(requestedUserId)) {
            throw new UnauthorizedReservationAccessException("Cannot perform payment operations for another user");
        }
        return principal.userId();
    }

    private Long resolveReadUserId(PeakPassUserPrincipal principal, Long requestedUserId) {
        if (principal == null) {
            return requestedUserId;
        }
        if (principal.role() == UserRole.ADMIN) {
            return requestedUserId;
        }
        if (requestedUserId != null && !principal.userId().equals(requestedUserId)) {
            throw new UnauthorizedReservationAccessException("Cannot inspect payment records for another user");
        }
        return principal.userId();
    }
}
