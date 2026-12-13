package com.peakpass.service;

import com.peakpass.entity.Booking;
import com.peakpass.entity.Event;
import com.peakpass.entity.EventInventory;
import com.peakpass.entity.TicketReservation;
import com.peakpass.entity.TicketType;
import com.peakpass.entity.User;
import com.peakpass.enums.BookingStatus;
import com.peakpass.enums.EventStatus;
import com.peakpass.enums.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

final class TestDataFactory {

    private TestDataFactory() {
    }

    static User sampleUser() {
        return User.builder()
                .id(1L)
                .fullName("Alice Johnson")
                .email("alice@peakpass.local")
                .phone("+1-555-0101")
                .build();
    }

    static Event sampleActiveEvent() {
        return Event.builder()
                .id(10L)
                .name("PeakPass Summit 2027")
                .description("High-concurrency engineering conference")
                .venue("Main Arena")
                .city("Mumbai")
                .bannerUrl("/images/events/peakpass-live.webp")
                .eventDate(LocalDateTime.now().plusDays(14))
                .status(EventStatus.ACTIVE)
                .build();
    }

    static Event sampleComingSoonEvent() {
        return Event.builder()
                .id(11L)
                .name("Indie Festival Future")
                .description("Scheduled more than 30 days out")
                .venue("Racecourse")
                .eventDate(LocalDateTime.now().plusDays(45))
                .status(EventStatus.ACTIVE)
                .build();
    }

    static Event samplePastEvent() {
        return Event.builder()
                .id(12L)
                .name("Past Showcase")
                .description("Already occurred")
                .venue("Hall A")
                .eventDate(LocalDateTime.now().minusDays(2))
                .status(EventStatus.ACTIVE)
                .build();
    }

    static TicketType sampleTicketType() {
        return TicketType.builder()
                .id(20L)
                .name("VIP")
                .description("VIP access")
                .build();
    }

    static EventInventory sampleInventory(int totalQuantity, int availableQuantity) {
        return EventInventory.builder()
                .id(100L)
                .event(sampleActiveEvent())
                .ticketType(sampleTicketType())
                .price(new BigDecimal("150.00"))
                .totalQuantity(totalQuantity)
                .availableQuantity(availableQuantity)
                .version(0L)
                .build();
    }

    static Booking sampleBooking(
            User user,
            EventInventory inventory,
            int quantity
    ) {
        Booking booking = Booking.builder()
                .id(500L)
                .bookingReference("PP-TEST12345678")
                .user(user)
                .event(inventory.getEvent())
                .ticketType(inventory.getTicketType())
                .eventInventory(inventory)
                .quantity(quantity)
                .unitPrice(inventory.getPrice())
                .totalAmount(inventory.getPrice().multiply(BigDecimal.valueOf(quantity)))
                .status(BookingStatus.CONFIRMED)
                .ticketVerificationToken("PKT.TEST_VERIFY_TOKEN_" + quantity)
                .entryCode("8K7M2P9Q")
                .entryUsed(false)
                .build();
        booking.setCreatedAt(Instant.now());
        booking.setUpdatedAt(Instant.now());
        return booking;
    }

    static TicketReservation sampleHeldReservation(User user, EventInventory inventory, int quantity) {
        Instant now = Instant.now();
        TicketReservation reservation = TicketReservation.builder()
                .id(700L)
                .reservationId("RES-TEST1234567890")
                .user(user)
                .event(inventory.getEvent())
                .ticketType(inventory.getTicketType())
                .eventInventory(inventory)
                .quantity(quantity)
                .unitPrice(inventory.getPrice())
                .totalAmount(inventory.getPrice().multiply(BigDecimal.valueOf(quantity)))
                .status(ReservationStatus.HELD)
                .inventoryReleased(false)
                .expiresAt(now.plusSeconds(300))
                .build();
        reservation.setCreatedAt(now);
        reservation.setUpdatedAt(now);
        return reservation;
    }
}
