package com.softwarelecture.ticket.domain.model;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReservationTest {
    private Reservation reservation() {
        return Reservation.create(UUID.randomUUID(), 1L, "Ada Yılmaz", "ada@example.com", 3,
                new BigDecimal("125.50"), Instant.parse("2030-01-01T12:00:00Z"));
    }

    @Test
    void calculatesPriceOnServerWithoutFloatingPointRounding() {
        assertEquals(new BigDecimal("376.50"), reservation().getTotalPrice());
    }

    @Test
    void newReservationIsActiveWithAnId() {
        Reservation reservation = reservation();

        assertEquals(ReservationStatus.ACTIVE, reservation.getStatus());
        assertNotNull(reservation.getId());
    }

    @Test
    void cancellingMarksTheReservationCancelled() {
        Reservation reservation = reservation();

        reservation.cancel(reservation.getCreatedAt());

        assertEquals(ReservationStatus.CANCELLED, reservation.getStatus());
    }

    @Test
    void cannotCancelTwice() {
        Reservation reservation = reservation();
        reservation.cancel(reservation.getCreatedAt());

        assertThrows(DomainException.class, () -> reservation.cancel(reservation.getCreatedAt()));
    }

    @Test
    void rejectsBlankCustomerName() {
        UUID user = UUID.randomUUID();
        Instant now = Instant.now();

        assertThrows(DomainException.class,
                () -> Reservation.create(user, 1L, " ", "ada@example.com", 1, BigDecimal.ONE, now));
    }

    @Test
    void rejectsInvalidCustomerEmail() {
        UUID user = UUID.randomUUID();
        Instant now = Instant.now();

        assertThrows(DomainException.class,
                () -> Reservation.create(user, 1L, "Ada", "invalid", 1, BigDecimal.ONE, now));
    }
}
