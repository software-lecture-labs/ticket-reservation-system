package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingViewTest {
    @Test
    void timesAreShownInTurkeyTimeAndInTurkish() {
        assertEquals("27 Kasım 2026 Cuma, 23:31",
                BookingView.formatTime(Instant.parse("2026-11-27T20:31:33.614931316Z")));
    }

    @Test
    void turkeyTimeCanFallOnTheNextDay() {
        assertEquals("28 Kasım 2026 Cumartesi, 01:30",
                BookingView.formatTime(Instant.parse("2026-11-27T22:30:00Z")));
    }

    @Test
    void postedSeatValuesAreCleanedAndSorted() {
        assertEquals(List.of(), BookingView.parseSeats(null));
        assertEquals(List.of(3, 12), BookingView.parseSeats(new String[] {"12", "3", "3", "0", "-1", "abc", ""}));
    }

    @Test
    void emptyOrTooLargeSelectionIsRejected() {
        assertEquals("En az bir koltuk seç.", BookingView.selectionProblem(List.of()));
        assertNull(BookingView.selectionProblem(List.of(1)));
        assertNotNull(BookingView.selectionProblem(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)));
    }

    @Test
    void occupiedSeatsAreNeverSelectedAndSeatsAreGroupedByHundred() {
        List<EventSeat> seats = IntStream.rangeClosed(1, 101)
                .mapToObj(number -> EventSeat.available(1L, number)).toList();
        seats.get(1).assignTo(UUID.randomUUID());

        List<BookingView.SeatGroup> groups = BookingView.groupSeats(seats, List.of(1, 2));

        assertEquals(List.of("1–100", "101–101"), groups.stream().map(BookingView.SeatGroup::getLabel).toList());
        assertTrue(groups.get(0).getSeats().get(0).isSelected());
        assertFalse(groups.get(0).getSeats().get(1).isAvailable());
        assertFalse(groups.get(0).getSeats().get(1).isSelected());
    }

    @Test
    void freeReservationsDoNotMentionPaymentWhileWaiting() {
        assertEquals("Onay bekliyor", BookingView.statusText(ReservationStatus.ACTIVE, BigDecimal.ZERO));
        assertEquals("Ödeme bekliyor", BookingView.statusText(ReservationStatus.ACTIVE, BigDecimal.TEN));
        assertEquals("İptal edildi", BookingView.statusText(ReservationStatus.CANCELLED, BigDecimal.ZERO));
    }

    @Test
    void seatNumbersAreListedWithoutBrackets() {
        assertEquals("1", BookingView.seatText(List.of(1)));
        assertEquals("3, 4, 12", BookingView.seatText(List.of(12, 3, 4)));
    }
}
