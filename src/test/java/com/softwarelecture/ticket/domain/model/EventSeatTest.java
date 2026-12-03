package com.softwarelecture.ticket.domain.model;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSeatTest {
    private final EventSeat seat = EventSeat.available(1L, 3);
    private final UUID reservation = UUID.randomUUID();

    @Test
    void assignedSeatBelongsToItsReservation() {
        seat.assignTo(reservation);

        assertFalse(seat.isAvailable());
        assertEquals(reservation, seat.getReservationId());
    }

    @Test
    void assignedSeatCannotBeTakenByAnotherReservation() {
        seat.assignTo(reservation);
        UUID other = UUID.randomUUID();

        assertThrows(DomainException.class, () -> seat.assignTo(other));
    }

    @Test
    void onlyTheOwningReservationCanReleaseASeat() {
        seat.assignTo(reservation);
        UUID other = UUID.randomUUID();

        assertThrows(IllegalStateException.class, () -> seat.release(other));
    }

    @Test
    void releasedSeatIsAvailableAgain() {
        seat.assignTo(reservation);

        seat.release(reservation);

        assertTrue(seat.isAvailable());
    }

    @Test
    void releasedSeatCanBeAssignedToANewReservation() {
        seat.assignTo(reservation);
        seat.release(reservation);

        seat.assignTo(UUID.randomUUID());

        assertFalse(seat.isAvailable());
    }

    @Test
    void rejectsMissingEvent() {
        assertThrows(DomainException.class, () -> EventSeat.available(null, 1));
    }

    @Test
    void rejectsNonPositiveSeatNumber() {
        assertThrows(DomainException.class, () -> EventSeat.available(1L, 0));
    }

    @Test
    void rejectsMissingReservation() {
        assertThrows(DomainException.class, () -> seat.assignTo(null));
    }
}
