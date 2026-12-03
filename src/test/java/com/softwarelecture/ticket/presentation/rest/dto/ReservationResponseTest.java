package com.softwarelecture.ticket.presentation.rest.dto;

import com.softwarelecture.ticket.domain.model.Reservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReservationResponseTest {
    private static final Instant CREATED = Instant.parse("2030-01-01T10:00:00Z");

    @Test
    void copiesReservationFieldsAndHoldExpiry() {
        Reservation reservation = Reservation.create(UUID.randomUUID(), 7L, "Ayşe", "ayse@example.com", 2,
                new BigDecimal("100.00"), CREATED, CREATED.plusSeconds(900), List.of(4, 5));

        ReservationResponse response = new ReservationResponse(reservation);

        assertEquals(reservation.getId().toString(), response.id);
        assertEquals(7L, response.eventId);
        assertEquals(2, response.quantity);
        assertEquals(new BigDecimal("200.00"), response.totalPrice);
        assertEquals("ACTIVE", response.status);
        assertEquals("2030-01-01T10:00:00Z", response.createdAt);
        assertEquals("2030-01-01T10:15:00Z", response.expiresAt);
        assertEquals(List.of(4, 5), response.seatNumbers);
    }
}
