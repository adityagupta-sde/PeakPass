package com.peakpass.service;

import com.peakpass.config.RazorpayProperties;
import com.peakpass.dto.CreatePaymentOrderRequest;
import com.peakpass.dto.PaymentOrderResponse;
import com.peakpass.dto.PaymentVerificationResponse;
import com.peakpass.dto.VerifyPaymentRequest;
import com.peakpass.dto.WebhookAckResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.Payment;
import com.peakpass.entity.PaymentWebhookEvent;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.User;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;
import com.peakpass.enums.ReservationStatus;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.InvalidPaymentSignatureException;
import com.peakpass.exception.PaymentGatewayException;
import com.peakpass.exception.RedisUnavailableException;
import com.peakpass.exception.ReservationExpiredException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.BookingRepository;
import com.peakpass.repository.EventInventoryRepository;
import com.peakpass.repository.PaymentRepository;
import com.peakpass.repository.PaymentWebhookEventRepository;
import com.peakpass.repository.TicketReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentWebhookEventRepository webhookEventRepository;
    @Mock
    private TicketReservationRepository ticketReservationRepository;
    @Mock
    private EventInventoryRepository eventInventoryRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private RazorpayGateway razorpayGateway;
    @Mock
    private RedisReservationGateway redisGateway;
    @Mock
    private ReservationExpirationWorker expirationWorker;

    private RazorpaySignatureVerifier signatureVerifier;
    private RazorpayProperties razorpayProperties;
    private ObjectMapper objectMapper;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        signatureVerifier = new RazorpaySignatureVerifier();
        razorpayProperties = new RazorpayProperties();
        razorpayProperties.setKeyId("rzp_test_key123");
        razorpayProperties.setKeySecret("rzp_test_secret_abc");
        razorpayProperties.setWebhookSecret("whsec_test_xyz");
        razorpayProperties.setCurrency("INR");
        objectMapper = JsonMapper.builder().build();

        paymentService = new PaymentService(
                paymentRepository,
                webhookEventRepository,
                ticketReservationRepository,
                eventInventoryRepository,
                bookingRepository,
                razorpayGateway,
                signatureVerifier,
                razorpayProperties,
                redisGateway,
                expirationWorker,
                objectMapper
        );
    }

    @Test
    void createOrder_createsRazorpayOrderAndPersistsPaymentInRupees() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        inventory.setPrice(new BigDecimal("499.00"));
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);

        when(ticketReservationRepository.findWithDetailsByReservationId(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(paymentRepository.findByReservationIdAndStatusIn(eq(reservation.getReservationId()), any()))
                .thenReturn(List.of());
        when(razorpayGateway.createOrder(
                eq(new BigDecimal("499.00")), eq("INR"), eq(reservation.getReservationId()), any()))
                .thenReturn(new RazorpayGateway.RazorpayOrderResult(
                        "order_TEST001", new BigDecimal("499.00"), "INR", "created"));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(800L);
            return p;
        });

        PaymentOrderResponse response = paymentService.createOrder(
                new CreatePaymentOrderRequest(reservation.getReservationId(), 1L), null);

        assertEquals(800L, response.paymentId());
        assertEquals("order_TEST001", response.razorpayOrderId());
        assertEquals("rzp_test_key123", response.razorpayKeyId());
        assertEquals(new BigDecimal("499.00"), response.amount());
        assertEquals(PaymentStatus.CREATED, response.status());
    }

    @Test
    void createOrder_rejectsAmountWithMoreThanTwoDecimalPlaces() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setTotalAmount(new BigDecimal("499.125"));

        when(ticketReservationRepository.findWithDetailsByReservationId(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(paymentRepository.findByReservationIdAndStatusIn(eq(reservation.getReservationId()), any()))
                .thenReturn(List.of());

        assertThrows(InvalidBookingRequestException.class, () -> paymentService.createOrder(
                new CreatePaymentOrderRequest(reservation.getReservationId(), 1L), null));
        verify(paymentRepository, never()).save(any());
        verifyNoInteractions(razorpayGateway);
    }

    @Test
    void createOrder_rejectsExpiredReservation() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setExpiresAt(Instant.now().minusSeconds(10));

        when(ticketReservationRepository.findWithDetailsByReservationId(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(paymentRepository.findByReservationIdAndStatusIn(eq(reservation.getReservationId()), any()))
                .thenReturn(List.of());

        assertThrows(ReservationExpiredException.class, () -> paymentService.createOrder(
                new CreatePaymentOrderRequest(reservation.getReservationId(), 1L), null));
        verify(expirationWorker).expireSingleReservation(700L);
        verifyNoInteractions(razorpayGateway);
    }

    @Test
    void verifyPayment_confirmsBookingAndHandlesRedisSyncFailureGracefully() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 2);
        Payment payment = samplePayment(user, reservation, "order_TEST002", PaymentStatus.CREATED);
        String sig = signatureVerifier.computeHmacHex("order_TEST002|pay_TEST002", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_TEST002")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(eventInventoryRepository.decrementAvailableQuantityAtomically(100L, 2)).thenReturn(1);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(910L);
            return b;
        });
        when(ticketReservationRepository.save(reservation)).thenReturn(reservation);
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(redisGateway.confirmReservation(eq(reservation.getReservationId()), anyString()))
                .thenThrow(new RedisUnavailableException("Redis offline"));

        PaymentVerificationResponse response = paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_TEST002", "pay_TEST002", sig));

        assertTrue(response.bookingConfirmed());
        assertFalse(response.refundInitiated());
        assertEquals(PaymentStatus.CAPTURED, response.paymentStatus());
        assertEquals(ReservationStatus.CONFIRMED, reservation.getStatus());
        assertNotNull(response.booking());
        assertEquals(910L, response.booking().id());
    }

    @Test
    void verifyPayment_rejectsInvalidSignature() {
        assertThrows(InvalidPaymentSignatureException.class, () -> paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_TEST003", "pay_TEST003", "bad_signature")));
        verifyNoInteractions(paymentRepository, bookingRepository);
    }

    @Test
    void verifyPayment_rejectsUnauthorizedUser() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_TEST004", PaymentStatus.CREATED);
        String sig = signatureVerifier.computeHmacHex("order_TEST004|pay_TEST004", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_TEST004")).thenReturn(Optional.of(payment));

        assertThrows(UnauthorizedReservationAccessException.class, () -> paymentService.verifyPayment(
                new VerifyPaymentRequest(999L, "order_TEST004", "pay_TEST004", sig)));
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void verifyPayment_isIdempotentWhenAlreadyCaptured() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Booking booking = TestDataFactory.sampleBooking(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_TEST005", PaymentStatus.CAPTURED);
        payment.setRazorpayPaymentId("pay_TEST005");
        payment.setBooking(booking);
        payment.setVerifiedAt(Instant.now());
        String sig = signatureVerifier.computeHmacHex("order_TEST005|pay_TEST005", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_TEST005")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));

        PaymentVerificationResponse response = paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_TEST005", "pay_TEST005", sig));

        assertTrue(response.bookingConfirmed());
        assertEquals(booking.getBookingReference(), response.booking().bookingReference());
        verifyNoInteractions(bookingRepository, eventInventoryRepository);
    }

    @Test
    void verifyPayment_triggersAutoRefundWhenReservationAlreadyExpired() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setStatus(ReservationStatus.EXPIRED);
        Payment payment = samplePayment(user, reservation, "order_EXP001", PaymentStatus.CREATED);
        String sig = signatureVerifier.computeHmacHex("order_EXP001|pay_EXP001", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_EXP001")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(razorpayGateway.refundPayment(eq("pay_EXP001"), eq(payment.getAmount()), anyString()))
                .thenReturn(new RazorpayGateway.RazorpayRefundResult("rfnd_1", "processed"));
        when(paymentRepository.save(payment)).thenReturn(payment);

        PaymentVerificationResponse response = paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_EXP001", "pay_EXP001", sig));

        assertFalse(response.bookingConfirmed());
        assertTrue(response.refundInitiated());
        assertEquals(PaymentStatus.REFUNDED, response.paymentStatus());
        assertNull(response.booking());
        verifyNoInteractions(bookingRepository, eventInventoryRepository);
    }

    @Test
    void verifyPayment_marksRefundRequiredIfAutoRefundFails() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        reservation.setStatus(ReservationStatus.EXPIRED);
        Payment payment = samplePayment(user, reservation, "order_EXP002", PaymentStatus.CREATED);
        String sig = signatureVerifier.computeHmacHex("order_EXP002|pay_EXP002", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_EXP002")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(razorpayGateway.refundPayment(eq("pay_EXP002"), any(BigDecimal.class), anyString()))
                .thenThrow(new PaymentGatewayException("Razorpay refund timeout"));
        when(paymentRepository.save(payment)).thenReturn(payment);

        PaymentVerificationResponse response = paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_EXP002", "pay_EXP002", sig));

        assertFalse(response.bookingConfirmed());
        assertTrue(response.refundInitiated());
        assertEquals(PaymentStatus.REFUND_REQUIRED, response.paymentStatus());
    }

    @Test
    void verifyPayment_propagatesDatabaseFailureDuringBookingSave() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_DBFAIL", PaymentStatus.CREATED);
        String sig = signatureVerifier.computeHmacHex("order_DBFAIL|pay_DBFAIL", razorpayProperties.getKeySecret());

        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_DBFAIL")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(eventInventoryRepository.decrementAvailableQuantityAtomically(100L, 1)).thenReturn(1);
        when(bookingRepository.save(any(Booking.class)))
                .thenThrow(new DataAccessResourceFailureException("MySQL write timeout"));

        assertThrows(DataAccessResourceFailureException.class, () -> paymentService.verifyPayment(
                new VerifyPaymentRequest(1L, "order_DBFAIL", "pay_DBFAIL", sig)));
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void handleWebhook_capturesPaymentAndIgnoresDuplicateEvent() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_WH001", PaymentStatus.CREATED);

        String payload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_WH001",
                        "order_id": "order_WH001"
                      }
                    }
                  }
                }
                """;
        String sig = signatureVerifier.computeHmacHex(payload, razorpayProperties.getWebhookSecret());

        when(webhookEventRepository.existsByEventId("evt_001")).thenReturn(false).thenReturn(true);
        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_WH001")).thenReturn(Optional.of(payment));
        when(ticketReservationRepository.findByReservationIdForUpdate(reservation.getReservationId()))
                .thenReturn(Optional.of(reservation));
        when(eventInventoryRepository.decrementAvailableQuantityAtomically(100L, 1)).thenReturn(1);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(920L);
            return b;
        });
        when(ticketReservationRepository.save(reservation)).thenReturn(reservation);
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        WebhookAckResponse first = paymentService.handleWebhook(payload, sig, "evt_001");
        assertTrue(first.accepted());
        assertFalse(first.duplicate());
        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());

        WebhookAckResponse second = paymentService.handleWebhook(payload, sig, "evt_001");
        assertTrue(second.accepted());
        assertTrue(second.duplicate());
    }

    @Test
    void handleWebhook_rejectsInvalidSignatureAndRecordsPaymentFailed() {
        String payload = """
                {
                  "event": "payment.failed",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_FAIL1",
                        "order_id": "order_FAIL1",
                        "error_description": "Card declined"
                      }
                    }
                  }
                }
                """;
        assertThrows(InvalidPaymentSignatureException.class,
                () -> paymentService.handleWebhook(payload, "wrong_sig", "evt_fail"));

        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_FAIL1", PaymentStatus.CREATED);
        String validSig = signatureVerifier.computeHmacHex(payload, razorpayProperties.getWebhookSecret());

        when(webhookEventRepository.existsByEventId("evt_fail")).thenReturn(false);
        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_FAIL1")).thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        WebhookAckResponse ack = paymentService.handleWebhook(payload, validSig, "evt_fail");
        assertTrue(ack.accepted());
        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        assertEquals("Card declined", payment.getFailureReason());
    }

    @Test
    void handleWebhook_recordsAuthorizedPendingStateWithoutConfirmingBooking() {
        User user = TestDataFactory.sampleUser();
        EventInventory inventory = TestDataFactory.sampleInventory(10, 5);
        TicketReservation reservation = TestDataFactory.sampleHeldReservation(user, inventory, 1);
        Payment payment = samplePayment(user, reservation, "order_AUTH1", PaymentStatus.CREATED);

        String payload = """
                {
                  "event": "payment.authorized",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_AUTH1",
                        "order_id": "order_AUTH1"
                      }
                    }
                  }
                }
                """;
        String sig = signatureVerifier.computeHmacHex(payload, razorpayProperties.getWebhookSecret());

        when(webhookEventRepository.existsByEventId("evt_auth1")).thenReturn(false);
        when(paymentRepository.findByRazorpayOrderIdForUpdate("order_AUTH1")).thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        WebhookAckResponse ack = paymentService.handleWebhook(payload, sig, "evt_auth1");

        assertTrue(ack.accepted());
        assertFalse(ack.duplicate());
        assertEquals(PaymentStatus.AUTHORIZED, payment.getStatus());
        assertEquals("pay_AUTH1", payment.getRazorpayPaymentId());
        verifyNoInteractions(bookingRepository, eventInventoryRepository);
    }

    private Payment samplePayment(User user, TicketReservation reservation, String orderId, PaymentStatus status) {
        return Payment.builder()
                .id(800L)
                .paymentReference("PAY-TEST123")
                .reservationId(reservation.getReservationId())
                .user(user)
                .razorpayOrderId(orderId)
                .amount(new BigDecimal("150.00"))
                .currency("INR")
                .status(status)
                .build();
    }

    @Test
    void initiateRefundForCancelledBooking_initiatesOnceAndMarksRefundRequiredOnGatewayFailure() {
        User user = TestDataFactory.sampleUser();
        EventInventory inv = TestDataFactory.sampleInventory(50, 48);
        Booking booking = TestDataFactory.sampleBooking(user, inv, 1);
        TicketReservation res = TestDataFactory.sampleHeldReservation(user, inv, 1);
        Payment payment = samplePayment(user, res, "order_REF1", PaymentStatus.CAPTURED);
        payment.setBooking(booking);
        payment.setRazorpayPaymentId("pay_REF1");

        when(paymentRepository.findByBookingIdForUpdate(500L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(razorpayGateway.refundPayment(eq("pay_REF1"), eq(new BigDecimal("150.00")), any()))
                .thenThrow(new PaymentGatewayException("Razorpay timeout"))
                .thenReturn(new RazorpayGateway.RazorpayRefundResult("rfnd_OK_1", "processed"));

        Payment failedAttempt = paymentService.initiateRefundForCancelledBooking(booking, "Cancelled by user");
        assertEquals(PaymentStatus.REFUND_REQUIRED, failedAttempt.getStatus());
        assertEquals(RefundStatus.FAILED, failedAttempt.getRefundStatus());

        Payment retrySuccess = paymentService.initiateRefundForCancelledBooking(booking, "24h retry");
        assertEquals(PaymentStatus.REFUNDED, retrySuccess.getStatus());
        assertEquals(RefundStatus.PROCESSED, retrySuccess.getRefundStatus());
        assertEquals("rfnd_OK_1", retrySuccess.getRazorpayRefundId());

        Payment duplicateAttempt = paymentService.initiateRefundForCancelledBooking(booking, "Duplicate");
        assertEquals(PaymentStatus.REFUNDED, duplicateAttempt.getStatus());
        verify(razorpayGateway, times(2)).refundPayment(eq("pay_REF1"), eq(new BigDecimal("150.00")), any());
    }
}
