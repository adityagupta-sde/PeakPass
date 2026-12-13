package com.peakpass.service;

import com.peakpass.config.RazorpayProperties;
import com.peakpass.dto.BookingResponse;
import com.peakpass.dto.CreatePaymentOrderRequest;
import com.peakpass.dto.PaymentOrderResponse;
import com.peakpass.dto.PaymentStatusResponse;
import com.peakpass.dto.PaymentVerificationResponse;
import com.peakpass.dto.VerifyPaymentRequest;
import com.peakpass.dto.WebhookAckResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Payment;
import com.peakpass.entity.PaymentWebhookEvent;
import com.peakpass.entity.TicketReservation;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.enums.WebhookProcessingStatus;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.InvalidPaymentSignatureException;
import com.peakpass.exception.PaymentGatewayException;
import com.peakpass.exception.PaymentStateException;
import com.peakpass.exception.RedisUnavailableException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.ReservationStateException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.PaymentWebhookEventRepository;
import com.peakpass.repository.TicketReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final TicketReservationRepository ticketReservationRepository;
    private final EventInventoryRepository eventInventoryRepository;
    private final BookingRepository bookingRepository;
    private final RazorpayGateway razorpayGateway;
    private final RazorpaySignatureVerifier signatureVerifier;
    private final RazorpayProperties razorpayProperties;
    private final RedisReservationGateway redisGateway;
    private final ReservationExpirationWorker expirationWorker;
    private final ObjectMapper objectMapper;

    public PaymentOrderResponse createOrder(CreatePaymentOrderRequest request, String rawIdempotencyKey) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);

        TicketReservation reservation = ticketReservationRepository
                .findWithDetailsByReservationId(request.reservationId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Reservation not found: " + request.reservationId()));

        if (!reservation.getUser().getId().equals(request.userId())) {
            throw new UnauthorizedReservationAccessException(
                    "User " + request.userId() + " is not authorized to pay for reservation "
                            + request.reservationId());
        }

        if (idempotencyKey != null) {
            Optional<Payment> idemExisting = paymentRepository.findByReservationIdAndIdempotencyKey(
                    reservation.getReservationId(), idempotencyKey);
            if (idemExisting.isPresent()) {
                return toOrderResponse(idemExisting.get(), reservation.getExpiresAt());
            }
        }

        List<Payment> existingActive = paymentRepository.findByReservationIdAndStatusIn(
                reservation.getReservationId(),
                List.of(PaymentStatus.CREATED, PaymentStatus.AUTHORIZED, PaymentStatus.CAPTURED));
        if (!existingActive.isEmpty()) {
            Payment first = existingActive.getFirst();
            if (first.getStatus() == PaymentStatus.CAPTURED) {
                throw new PaymentStateException("Payment has already been captured for reservation "
                        + reservation.getReservationId());
            }
            return toOrderResponse(first, reservation.getExpiresAt());
        }

        if (reservation.getStatus() == ReservationStatus.EXPIRED
                || (reservation.getStatus() == ReservationStatus.HELD
                && !reservation.getExpiresAt().isAfter(Instant.now()))) {
            if (reservation.getStatus() == ReservationStatus.HELD) {
                tryExpireSafely(reservation.getId());
            }
            throw new ReservationExpiredException("Reservation " + reservation.getReservationId() + " has expired");
        }

        if (reservation.getStatus() != ReservationStatus.HELD) {
            throw new ReservationStateException(
                    "Cannot create payment order for reservation in status: " + reservation.getStatus());
        }

        BigDecimal amount = validateRupeeAmount(reservation.getTotalAmount());
        String currency = razorpayProperties.getCurrency() != null && !razorpayProperties.getCurrency().isBlank()
                ? razorpayProperties.getCurrency()
                : "INR";

        RazorpayGateway.RazorpayOrderResult orderResult = razorpayGateway.createOrder(
                amount,
                currency,
                reservation.getReservationId(),
                Map.of(
                        "reservationId", reservation.getReservationId(),
                        "userId", String.valueOf(reservation.getUser().getId()),
                        "eventId", String.valueOf(reservation.getEvent().getId())
                )
        );

        String paymentReference = "PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14).toUpperCase();
        Payment payment = Payment.builder()
                .paymentReference(paymentReference)
                .reservationId(reservation.getReservationId())
                .user(reservation.getUser())
                .razorpayOrderId(orderResult.orderId())
                .amount(orderResult.amount() != null ? orderResult.amount() : amount)
                .currency(orderResult.currency())
                .status(PaymentStatus.CREATED)
                .idempotencyKey(idempotencyKey)
                .build();

        try {
            Payment saved = paymentRepository.save(payment);
            return toOrderResponse(saved, reservation.getExpiresAt());
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyKey != null) {
                Optional<Payment> concurrent = paymentRepository.findByReservationIdAndIdempotencyKey(
                        reservation.getReservationId(), idempotencyKey);
                if (concurrent.isPresent()) {
                    return toOrderResponse(concurrent.get(), reservation.getExpiresAt());
                }
            }
            log.error("MySQL insert failed after creating razorpayOrderId={} for reservationId={}",
                    orderResult.orderId(), reservation.getReservationId(), ex);
            throw ex;
        }
    }

    @Transactional
    public PaymentVerificationResponse verifyPayment(VerifyPaymentRequest request) {
        if (!signatureVerifier.verifyPaymentSignature(
                request.razorpayOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature(),
                razorpayProperties.getKeySecret())) {
            throw new InvalidPaymentSignatureException("Invalid Razorpay payment signature");
        }

        Payment payment = paymentRepository.findByRazorpayOrderIdForUpdate(request.razorpayOrderId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment order not found: " + request.razorpayOrderId()));

        if (!payment.getUser().getId().equals(request.userId())) {
            throw new UnauthorizedReservationAccessException(
                    "User " + request.userId() + " is not authorized to verify payment for order "
                            + request.razorpayOrderId());
        }

        TicketReservation reservation = ticketReservationRepository
                .findByReservationIdForUpdate(payment.getReservationId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Reservation not found for payment: " + payment.getReservationId()));

        return processVerifiedPaymentCapture(
                payment, reservation, request.razorpayPaymentId(), request.razorpaySignature());
    }

    @Transactional
    public WebhookAckResponse handleWebhook(String rawPayload, String signatureHeader, String eventIdHeader) {
        if (!signatureVerifier.verifyWebhookSignature(
                rawPayload, signatureHeader, razorpayProperties.getWebhookSecret())) {
            throw new InvalidPaymentSignatureException("Invalid Razorpay webhook signature");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (Exception ex) {
            throw new InvalidBookingRequestException("Malformed Razorpay webhook JSON payload");
        }

        String eventType = textOrNull(root, "event");
        if (eventType == null) {
            throw new InvalidBookingRequestException("Missing 'event' field in Razorpay webhook payload");
        }

        String eventId = eventIdHeader != null && !eventIdHeader.isBlank()
                ? eventIdHeader.trim()
                : signatureVerifier.sha256Hex(rawPayload);

        JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
        JsonNode orderEntity = root.path("payload").path("order").path("entity");

        String razorpayPaymentId = textOrNull(paymentEntity, "id");
        String razorpayOrderId = textOrNull(paymentEntity, "order_id");
        if (razorpayOrderId == null) {
            razorpayOrderId = textOrNull(orderEntity, "id");
        }

        WebhookProcessingStatus processingStatus = WebhookProcessingStatus.IGNORED;
        String message = "Webhook event recorded";

        if (razorpayOrderId != null) {
            final String targetOrderId = razorpayOrderId;
            Optional<Payment> paymentOpt = paymentRepository.findByRazorpayOrderIdForUpdate(targetOrderId);
            if (webhookEventRepository.existsByEventId(eventId)) {
                return new WebhookAckResponse(true, true, eventId, eventType, "Duplicate webhook event ignored");
            }
            if (paymentOpt.isPresent()) {
                Payment payment = paymentOpt.get();
                if ("payment.captured".equals(eventType) || "order.paid".equals(eventType)) {
                    TicketReservation reservation = ticketReservationRepository
                            .findByReservationIdForUpdate(payment.getReservationId())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "Reservation not found for webhook order: " + targetOrderId));
                    PaymentVerificationResponse verification = processVerifiedPaymentCapture(
                            payment, reservation, razorpayPaymentId, null);
                    processingStatus = WebhookProcessingStatus.PROCESSED;
                    message = verification.message();
                } else if ("payment.authorized".equals(eventType)) {
                    recordPaymentAuthorized(payment, razorpayPaymentId);
                    processingStatus = WebhookProcessingStatus.PROCESSED;
                    message = "Payment authorized and pending capture";
                } else if ("payment.failed".equals(eventType)) {
                    recordPaymentFailure(payment, razorpayPaymentId, textOrNull(paymentEntity, "error_description"));
                    processingStatus = WebhookProcessingStatus.PROCESSED;
                    message = "Payment failure recorded";
                } else if ("refund.processed".equals(eventType)) {
                    String refundId = textOrNull(root.path("payload").path("refund").path("entity"), "id");
                    recordRefundProcessed(payment, refundId);
                    processingStatus = WebhookProcessingStatus.PROCESSED;
                    message = "Refund status updated";
                } else if ("refund.failed".equals(eventType)) {
                    String refundId = textOrNull(root.path("payload").path("refund").path("entity"), "id");
                    String err = textOrNull(root.path("payload").path("refund").path("entity"), "error_reason");
                    recordRefundFailed(payment, refundId, err != null ? err : "Razorpay reported refund failure");
                    processingStatus = WebhookProcessingStatus.PROCESSED;
                    message = "Refund failure recorded";
                }
            } else {
                log.warn("Webhook received for unknown razorpayOrderId={}", targetOrderId);
            }
        } else if (webhookEventRepository.existsByEventId(eventId)) {
            return new WebhookAckResponse(true, true, eventId, eventType, "Duplicate webhook event ignored");
        }

        PaymentWebhookEvent webhookEvent = PaymentWebhookEvent.builder()
                .eventId(eventId)
                .eventType(eventType)
                .razorpayOrderId(razorpayOrderId)
                .razorpayPaymentId(razorpayPaymentId)
                .payload(rawPayload)
                .processingStatus(processingStatus)
                .build();

        try {
            webhookEventRepository.save(webhookEvent);
        } catch (DataIntegrityViolationException ex) {
            return new WebhookAckResponse(true, true, eventId, eventType, "Duplicate webhook event ignored");
        }

        return new WebhookAckResponse(true, false, eventId, eventType, message);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getPaymentById(Long paymentId, Long userId) {
        Payment payment = paymentRepository.findWithDetailsById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found with id: " + paymentId));
        if (userId != null && !payment.getUser().getId().equals(userId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + userId + " is not authorized to view payment " + paymentId);
        }
        return toStatusResponse(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentStatusResponse> getPaymentsByReservation(String reservationId, Long userId) {
        TicketReservation reservation = ticketReservationRepository.findWithDetailsByReservationId(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));
        if (userId != null && !reservation.getUser().getId().equals(userId)) {
            throw new UnauthorizedReservationAccessException(
                    "User " + userId + " is not authorized to view payments for reservation " + reservationId);
        }
        return paymentRepository.findAllByReservationIdOrderByCreatedAtDesc(reservationId).stream()
                .map(this::toStatusResponse)
                .toList();
    }

    private PaymentVerificationResponse processVerifiedPaymentCapture(
            Payment payment,
            TicketReservation reservation,
            String razorpayPaymentId,
            String razorpaySignature
    ) {
        Instant now = Instant.now();

        if (payment.getStatus() == PaymentStatus.CAPTURED && payment.getBooking() != null) {
            return toVerificationResponse(payment, true, false,
                    "Payment already verified and booking confirmed",
                    BookingSupport.toBookingResponse(payment.getBooking()), payment.getVerifiedAt());
        }

        if (payment.getStatus() == PaymentStatus.REFUNDED
                || payment.getStatus() == PaymentStatus.REFUND_REQUIRED) {
            return toVerificationResponse(payment, false, true,
                    "Reservation was unavailable; payment marked for refund", null, payment.getVerifiedAt());
        }

        if (reservation.getStatus() == ReservationStatus.CONFIRMED && reservation.getBooking() != null) {
            markCaptured(payment, reservation.getBooking(), razorpayPaymentId, razorpaySignature, now);
            paymentRepository.save(payment);
            return toVerificationResponse(payment, true, false,
                    "Payment captured and linked to confirmed booking",
                    BookingSupport.toBookingResponse(reservation.getBooking()), now);
        }

        // Expired or cancelled holds must never confirm or re-allocate released inventory
        if (reservation.getStatus() != ReservationStatus.HELD || !reservation.getExpiresAt().isAfter(now)) {
            if (reservation.getStatus() == ReservationStatus.HELD) {
                tryExpireSafely(reservation.getId());
            }
            return handleLatePaymentRefund(payment, razorpayPaymentId, razorpaySignature, now,
                    "Reservation expired or cancelled before payment confirmation; refund initiated");
        }

        int updatedRows = eventInventoryRepository.decrementAvailableQuantityAtomically(
                reservation.getEventInventory().getId(), reservation.getQuantity());
        if (updatedRows == 0) {
            return handleLatePaymentRefund(payment, razorpayPaymentId, razorpaySignature, now,
                    "MySQL inventory could not satisfy booking during payment confirmation; refund initiated");
        }

        Booking booking = BookingSupport.buildConfirmedBooking(
                reservation.getUser(),
                reservation.getEventInventory(),
                reservation.getQuantity()
        );
        booking.setReservationId(reservation.getReservationId());
        Booking savedBooking = bookingRepository.save(booking);

        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservation.setBooking(savedBooking);
        ticketReservationRepository.save(reservation);

        markCaptured(payment, savedBooking, razorpayPaymentId, razorpaySignature, now);
        Payment savedPayment = paymentRepository.save(payment);

        try {
            redisGateway.confirmReservation(reservation.getReservationId(), savedBooking.getBookingReference());
        } catch (RedisUnavailableException ex) {
            log.warn("MySQL booking confirmed ({}), but Redis sync failed for reservationId={}: {}",
                    savedBooking.getBookingReference(), reservation.getReservationId(), ex.getMessage());
        }

        return toVerificationResponse(savedPayment, true, false,
                "Payment verified and booking confirmed",
                BookingSupport.toBookingResponse(savedBooking), now);
    }

    private PaymentVerificationResponse handleLatePaymentRefund(
            Payment payment,
            String razorpayPaymentId,
            String razorpaySignature,
            Instant now,
            String reason
    ) {
        payment.setRazorpayPaymentId(razorpayPaymentId);
        if (razorpaySignature != null) {
            payment.setRazorpaySignature(razorpaySignature);
        }
        payment.setVerifiedAt(now);
        payment.setCapturedAt(now);
        payment.setFailureReason(reason);

        try {
            if (razorpayPaymentId != null && !razorpayPaymentId.isBlank()) {
                RazorpayGateway.RazorpayRefundResult refundResult =
                        razorpayGateway.refundPayment(razorpayPaymentId, payment.getAmount(), reason);
                payment.setRazorpayRefundId(refundResult.refundId());
                payment.setRefundInitiatedAt(Instant.now());
                payment.setRefundAttempts(payment.getRefundAttempts() + 1);
                if ("processed".equalsIgnoreCase(refundResult.status())) {
                    payment.setStatus(PaymentStatus.REFUNDED);
                    payment.setRefundStatus(RefundStatus.PROCESSED);
                    payment.setRefundedAt(Instant.now());
                } else {
                    payment.setStatus(PaymentStatus.REFUND_PENDING);
                    payment.setRefundStatus(RefundStatus.PENDING);
                }
            } else {
                payment.setStatus(PaymentStatus.REFUND_REQUIRED);
                payment.setRefundStatus(RefundStatus.FAILED);
                payment.setRefundFailureReason("Missing Razorpay payment ID for automatic refund");
            }
        } catch (PaymentGatewayException ex) {
            log.error("Automatic refund failed for paymentId={}, marking REFUND_REQUIRED", razorpayPaymentId, ex);
            payment.setStatus(PaymentStatus.REFUND_REQUIRED);
            payment.setRefundStatus(RefundStatus.FAILED);
            payment.setRefundFailureReason(ex.getMessage());
            payment.setRefundAttempts(payment.getRefundAttempts() + 1);
        }

        Payment saved = paymentRepository.save(payment);
        return toVerificationResponse(saved, false, true, reason, null, now);
    }

    @Transactional
    public Payment initiateRefundForCancelledBooking(Booking booking, String reason) {
        if (booking == null || booking.getId() == null) {
            return null;
        }
        Optional<Payment> paymentOpt = paymentRepository.findByBookingIdForUpdate(booking.getId());
        if (paymentOpt.isEmpty()) {
            return null;
        }

        Payment payment = paymentOpt.get();
        if (payment.getStatus() == PaymentStatus.REFUNDED
                || payment.getRefundStatus() == RefundStatus.PROCESSED
                || (payment.getRefundStatus() == RefundStatus.PENDING
                && payment.getRazorpayRefundId() != null
                && !payment.getRazorpayRefundId().isBlank())) {
            return payment;
        }

        if (payment.getStatus() != PaymentStatus.CAPTURED
                && payment.getStatus() != PaymentStatus.REFUND_REQUIRED
                && payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            return payment;
        }

        Instant now = Instant.now();
        if (payment.getRefundInitiatedAt() == null) {
            payment.setRefundInitiatedAt(now);
        }
        payment.setRefundAttempts(payment.getRefundAttempts() + 1);

        String payId = payment.getRazorpayPaymentId();
        if (payId == null || payId.isBlank()) {
            payment.setStatus(PaymentStatus.REFUND_REQUIRED);
            payment.setRefundStatus(RefundStatus.FAILED);
            payment.setRefundFailureReason("Razorpay payment ID is missing; manual refund verification required");
            return paymentRepository.save(payment);
        }

        try {
            RazorpayGateway.RazorpayRefundResult refundResult = razorpayGateway.refundPayment(
                    payId,
                    payment.getAmount(),
                    reason != null ? reason : "Ticket cancelled by user (" + booking.getBookingReference() + ")"
            );
            payment.setRazorpayRefundId(refundResult.refundId());
            payment.setRefundFailureReason(null);
            if ("processed".equalsIgnoreCase(refundResult.status())) {
                payment.setStatus(PaymentStatus.REFUNDED);
                payment.setRefundStatus(RefundStatus.PROCESSED);
                payment.setRefundedAt(now);
            } else {
                payment.setStatus(PaymentStatus.REFUND_PENDING);
                payment.setRefundStatus(RefundStatus.PENDING);
            }
        } catch (PaymentGatewayException ex) {
            log.error("Cancellation refund initiation failed for bookingId={}, paymentId={}: {}",
                    booking.getId(), payId, ex.getMessage());
            payment.setStatus(PaymentStatus.REFUND_REQUIRED);
            payment.setRefundStatus(RefundStatus.FAILED);
            payment.setRefundFailureReason(ex.getMessage());
        }

        return paymentRepository.save(payment);
    }

    @Scheduled(fixedDelayString = "${peakpass.payment.refund-retry-interval-ms:60000}")
    @Transactional
    public void retryPendingCancellationRefunds() {
        Instant windowStart = Instant.now().minusSeconds(24L * 3600L);
        List<Payment> retryList = paymentRepository.findRetryEligibleCancellationRefunds(windowStart);
        for (Payment payment : retryList) {
            if (payment.getBooking() != null) {
                initiateRefundForCancelledBooking(
                        payment.getBooking(),
                        "24h retry refund for cancelled booking " + payment.getBooking().getBookingReference()
                );
            }
        }
    }

    private void markCaptured(
            Payment payment,
            Booking booking,
            String razorpayPaymentId,
            String razorpaySignature,
            Instant now
    ) {
        payment.setRazorpayPaymentId(razorpayPaymentId);
        if (razorpaySignature != null) {
            payment.setRazorpaySignature(razorpaySignature);
        }
        payment.setStatus(PaymentStatus.CAPTURED);
        payment.setBooking(booking);
        payment.setVerifiedAt(now);
        payment.setCapturedAt(now);
    }

    private void recordPaymentAuthorized(Payment payment, String razorpayPaymentId) {
        if (payment.getStatus() == PaymentStatus.CREATED) {
            payment.setStatus(PaymentStatus.AUTHORIZED);
            if (razorpayPaymentId != null && !razorpayPaymentId.isBlank()) {
                payment.setRazorpayPaymentId(razorpayPaymentId);
            }
            paymentRepository.save(payment);
        }
    }

    private void recordPaymentFailure(Payment payment, String razorpayPaymentId, String errorDescription) {
        if (payment.getStatus() == PaymentStatus.CREATED || payment.getStatus() == PaymentStatus.AUTHORIZED) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setRazorpayPaymentId(razorpayPaymentId);
            payment.setFailureReason(errorDescription);
            paymentRepository.save(payment);
        }
    }

    private void recordRefundProcessed(Payment payment, String refundId) {
        if (payment.getStatus().canTransitionTo(PaymentStatus.REFUNDED)) {
            payment.setStatus(PaymentStatus.REFUNDED);
            payment.setRefundStatus(RefundStatus.PROCESSED);
            if (refundId != null && !refundId.isBlank()) {
                payment.setRazorpayRefundId(refundId);
            }
            payment.setRefundFailureReason(null);
            if (payment.getRefundInitiatedAt() == null) {
                payment.setRefundInitiatedAt(Instant.now());
            }
            payment.setRefundedAt(Instant.now());
            paymentRepository.save(payment);
        }
    }

    private void recordRefundFailed(Payment payment, String refundId, String reason) {
        if (payment.getStatus().canTransitionTo(PaymentStatus.REFUND_REQUIRED)) {
            payment.setStatus(PaymentStatus.REFUND_REQUIRED);
            payment.setRefundStatus(RefundStatus.FAILED);
            if (refundId != null && !refundId.isBlank()) {
                payment.setRazorpayRefundId(refundId);
            }
            payment.setRefundFailureReason(reason);
            paymentRepository.save(payment);
        }
    }

    private void tryExpireSafely(Long reservationPkId) {
        try {
            expirationWorker.expireSingleReservation(reservationPkId);
        } catch (RedisUnavailableException ex) {
            log.warn("Could not release Redis during late expiry check for pk={}: {}", reservationPkId, ex.getMessage());
        }
    }

    private BigDecimal validateRupeeAmount(BigDecimal rawAmount) {
        if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidBookingRequestException("Payment amount in rupees must be greater than zero");
        }
        try {
            return rawAmount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new InvalidBookingRequestException(
                    "Payment amount cannot have more than 2 decimal places: " + rawAmount);
        }
    }

    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 128) {
            throw new InvalidBookingRequestException("Idempotency-Key must not exceed 128 characters");
        }
        return trimmed;
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asString(null);
        return (text == null || text.isBlank()) ? null : text;
    }

    private PaymentOrderResponse toOrderResponse(Payment payment, Instant expiresAt) {
        return new PaymentOrderResponse(
                payment.getId(),
                payment.getPaymentReference(),
                payment.getReservationId(),
                payment.getRazorpayOrderId(),
                razorpayProperties.getKeyId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                expiresAt,
                payment.getCreatedAt()
        );
    }

    private PaymentVerificationResponse toVerificationResponse(
            Payment payment,
            boolean bookingConfirmed,
            boolean refundInitiated,
            String message,
            BookingResponse booking,
            Instant verifiedAt
    ) {
        return new PaymentVerificationResponse(
                payment.getId(),
                payment.getPaymentReference(),
                payment.getReservationId(),
                payment.getRazorpayOrderId(),
                payment.getRazorpayPaymentId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                bookingConfirmed,
                refundInitiated,
                message,
                booking,
                verifiedAt
        );
    }

    private PaymentStatusResponse toStatusResponse(Payment payment) {
        Long bookingId = payment.getBooking() != null ? payment.getBooking().getId() : null;
        String bookingReference = payment.getBooking() != null ? payment.getBooking().getBookingReference() : null;
        return new PaymentStatusResponse(
                payment.getId(),
                payment.getPaymentReference(),
                payment.getReservationId(),
                payment.getUser().getId(),
                bookingId,
                bookingReference,
                payment.getRazorpayOrderId(),
                payment.getRazorpayPaymentId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getRefundStatus(),
                payment.getRazorpayRefundId(),
                payment.getRefundFailureReason(),
                payment.getFailureReason(),
                payment.getVerifiedAt(),
                payment.getCapturedAt(),
                payment.getRefundInitiatedAt(),
                payment.getRefundedAt(),
                payment.getCreatedAt()
        );
    }
}
