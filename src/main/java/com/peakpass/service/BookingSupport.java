package com.peakpass.service;

import com.peakpass.dto.BookingRequest;
import com.peakpass.dto.BookingResponse;
import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.Payment;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.PaymentStatus;
import com.peakpass.enums.RefundStatus;
import com.peakpass.exception.InvalidBookingRequestException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;

final class BookingSupport {

    static final long DEFAULT_BOOKING_WINDOW_DAYS = 30L;
    private static final SecureRandom TICKET_RANDOM = new SecureRandom();
    private static final char[] ENTRY_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
    private static final int ENTRY_CODE_LENGTH = 8;
    private static final DateTimeFormatter DATE_MSG_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' HH:mm");

    record BookingDisplayInfo(
            LocalDateTime bookingOpensAt,
            boolean bookable,
            String bookingState,
            String primaryTag,
            String urgencyTag
    ) {
    }

    private BookingSupport() {
    }

    static void validateBookingRequest(BookingRequest request) {
        if (request == null) {
            throw new InvalidBookingRequestException("Booking request must not be null");
        }
        if (request.userId() == null || request.eventId() == null || request.ticketTypeId() == null) {
            throw new InvalidBookingRequestException("User ID, event ID, and ticket type ID are required");
        }
        if (request.quantity() == null || request.quantity() <= 0) {
            throw new InvalidBookingRequestException("Booking quantity must be at least 1");
        }
    }

    static LocalDateTime resolveBookingOpensAt(Event event) {
        if (event.getBookingOpensAt() != null) {
            return event.getBookingOpensAt();
        }
        return event.getEventDate().minusDays(DEFAULT_BOOKING_WINDOW_DAYS);
    }

    static void validateEventActive(Event event) {
        validateEventActive(event, LocalDateTime.now());
    }

    static void validateEventActive(Event event, LocalDateTime now) {
        if (event.getStatus() != EventStatus.ACTIVE) {
            throw new InvalidBookingRequestException(
                    "Event '" + event.getName() + "' is not active for booking (status: " + event.getStatus() + ")");
        }
        if (!event.getEventDate().isAfter(now)) {
            throw new InvalidBookingRequestException(
                    "Event '" + event.getName() + "' has already passed and is closed for booking");
        }
        LocalDateTime opensAt = resolveBookingOpensAt(event);
        if (now.isBefore(opensAt)) {
            throw new InvalidBookingRequestException(
                    "Ticket booking for '" + event.getName() + "' starts on " + opensAt.format(DATE_MSG_FORMAT));
        }
    }

    static BookingDisplayInfo evaluateBookingDisplay(
            Event event,
            int totalCapacity,
            int availableTickets,
            LocalDateTime now) {
        LocalDateTime opensAt = resolveBookingOpensAt(event);

        if (event.getStatus() == EventStatus.CANCELLED) {
            return new BookingDisplayInfo(opensAt, false, "CANCELLED", "CANCELLED", null);
        }
        if (event.getStatus() == EventStatus.COMPLETED || !event.getEventDate().isAfter(now)) {
            return new BookingDisplayInfo(opensAt, false, "PAST", "PAST EVENT", null);
        }
        if (event.getStatus() != EventStatus.ACTIVE) {
            return new BookingDisplayInfo(
                    opensAt,
                    false,
                    "UNPUBLISHED",
                    event.getStatus().name().replace('_', ' '),
                    null
            );
        }
        if (now.isBefore(opensAt)) {
            return new BookingDisplayInfo(opensAt, false, "COMING_SOON", "COMING SOON", null);
        }
        if (totalCapacity <= 0) {
            return new BookingDisplayInfo(opensAt, false, "UNAVAILABLE", "TICKETS TBA", null);
        }
        if (availableTickets <= 0) {
            return new BookingDisplayInfo(opensAt, false, "SOLD_OUT", "SOLD OUT", null);
        }

        String urgencyTag = null;
        if (availableTickets <= 8 && availableTickets < totalCapacity) {
            urgencyTag = "ONLY " + availableTickets + " LEFT";
        } else if (availableTickets < totalCapacity && (availableTickets * 100.0 / totalCapacity) <= 45.0) {
            urgencyTag = "FAST SELLING";
        }

        return new BookingDisplayInfo(opensAt, true, "BOOKING_OPEN", "BOOKING OPEN", urgencyTag);
    }

    static String generateTicketVerificationToken() {
        byte[] bytes = new byte[32];
        TICKET_RANDOM.nextBytes(bytes);
        return "PKT." + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String generateEntryCode() {
        StringBuilder sb = new StringBuilder(ENTRY_CODE_LENGTH);
        for (int i = 0; i < ENTRY_CODE_LENGTH; i++) {
            sb.append(ENTRY_CODE_ALPHABET[TICKET_RANDOM.nextInt(ENTRY_CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    static Booking buildConfirmedBooking(
            User user,
            EventInventory inventory,
            int quantity
    ) {
        BigDecimal unitPrice = inventory.getPrice();
        BigDecimal totalAmount = unitPrice.multiply(BigDecimal.valueOf(quantity));

        return Booking.builder()
                .bookingReference("PP-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase())
                .user(user)
                .event(inventory.getEvent())
                .ticketType(inventory.getTicketType())
                .eventInventory(inventory)
                .quantity(quantity)
                .unitPrice(unitPrice)
                .totalAmount(totalAmount)
                .status(BookingStatus.CONFIRMED)
                .ticketVerificationToken(generateTicketVerificationToken())
                .entryCode(generateEntryCode())
                .entryUsed(false)
                .build();
    }

    static BookingResponse toBookingResponse(Booking booking) {
        return toBookingResponse(booking, null);
    }

    static BookingResponse toBookingResponse(Booking booking, Payment payment) {
        boolean isConfirmed = booking.getStatus() == BookingStatus.CONFIRMED;
        String ticketToken = isConfirmed ? booking.getTicketVerificationToken() : null;
        String entryCode = isConfirmed ? booking.getEntryCode() : null;

        RefundStatus refundStatus = payment != null ? payment.getRefundStatus() : RefundStatus.NONE;
        String razorpayRefundId = payment != null ? payment.getRazorpayRefundId() : null;
        Instant refundInitiatedAt = payment != null ? payment.getRefundInitiatedAt() : null;
        Instant refundedAt = payment != null ? payment.getRefundedAt() : null;
        String refundMessage = buildRefundMessage(booking, payment);

        return new BookingResponse(
                booking.getId(),
                booking.getBookingReference(),
                booking.getUser().getId(),
                booking.getUser().getFullName(),
                booking.getUser().getEmail(),
                booking.getEvent().getId(),
                booking.getEvent().getName(),
                booking.getEvent().getVenue(),
                booking.getEvent().getCity(),
                booking.getEvent().getBannerUrl(),
                booking.getEvent().getEventDate(),
                booking.getTicketType().getId(),
                booking.getTicketType().getName(),
                booking.getQuantity(),
                booking.getUnitPrice(),
                booking.getTotalAmount(),
                booking.getStatus(),
                ticketToken,
                entryCode,
                booking.isEntryUsed(),
                booking.getEntryUsedAt(),
                booking.getCancelledAt(),
                refundStatus,
                razorpayRefundId,
                refundInitiatedAt,
                refundedAt,
                refundMessage,
                booking.getCreatedAt()
        );
    }

    private static String buildRefundMessage(Booking booking, Payment payment) {
        if (booking.getStatus() != BookingStatus.CANCELLED) {
            return null;
        }
        if (payment == null) {
            return "Your ticket has been cancelled successfully.";
        }
        if (payment.getStatus() == PaymentStatus.REFUNDED || payment.getRefundStatus() == RefundStatus.PROCESSED) {
            return "Your ticket has been cancelled successfully. Refund has been initiated and processed to your original payment method. Actual bank credit time may depend on your bank or payment provider.";
        }
        if (payment.getStatus() == PaymentStatus.REFUND_PENDING || payment.getRefundStatus() == RefundStatus.PENDING) {
            return "Your ticket has been cancelled successfully. Your refund has been initiated to your original payment method and is awaiting provider settlement within 24 hours. The actual credit time may depend on your bank or payment provider.";
        }
        if (payment.getStatus() == PaymentStatus.REFUND_REQUIRED || payment.getRefundStatus() == RefundStatus.FAILED) {
            return "Your ticket has been cancelled successfully. Refund initiation to your original payment method is queued for processing within 24 hours (gateway retry pending). Actual credit time may depend on your bank or payment provider.";
        }
        return "Your ticket has been cancelled successfully.";
    }
}
