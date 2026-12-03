package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
    void missingSeatValuesGiveAnEmptySelection() {
        assertEquals(List.of(), BookingView.parseSeats(null));
    }

    @Test
    void postedSeatValuesAreCleanedAndSorted() {
        assertEquals(List.of(3, 12), BookingView.parseSeats(new String[] {"12", "3", "3", "0", "-1", "abc", ""}));
    }

    @Test
    void emptySelectionIsRejected() {
        assertEquals("En az bir koltuk seç.", BookingView.selectionProblem(List.of()));
    }

    @Test
    void selectionWithinTheLimitIsAccepted() {
        assertNull(BookingView.selectionProblem(List.of(1)));
    }

    @Test
    void tooLargeSelectionIsRejected() {
        assertNotNull(BookingView.selectionProblem(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)));
    }

    @Test
    void seatsAreGroupedByHundred() {
        assertEquals(List.of("1–100", "101–101"),
                groupedWithSecondSeatTaken().stream().map(BookingView.SeatGroup::getLabel).toList());
    }

    @Test
    void chosenFreeSeatIsSelected() {
        assertTrue(groupedWithSecondSeatTaken().get(0).getSeats().get(0).isSelected());
    }

    @Test
    void occupiedSeatIsNeverSelectedEvenWhenChosen() {
        BookingView.SeatChoice taken =groupedWithSecondSeatTaken().get(0).getSeats().get(1);

        assertFalse(taken.isAvailable());
        assertFalse(taken.isSelected());
    }

    @ParameterizedTest
    @CsvSource({
        "ACTIVE, Ödeme bekliyor",
        "CONFIRMED, Onaylandı",
        "CANCELLED, İptal edildi",
        "EXPIRED, Süresi doldu",
        "REFUND_PENDING, İade bekleniyor",
        "REFUNDED, İade edildi"
    })
    void everyStatusHasATurkishLabel(ReservationStatus status, String label) {
        assertEquals(label, BookingView.statusText(status));
    }

    @Test
    void freeReservationWaitingForApprovalDoesNotMentionPayment() {
        assertEquals("Onay bekliyor", BookingView.statusText(ReservationStatus.ACTIVE, BigDecimal.ZERO));
    }

    @Test
    void paidReservationWaitingForPaymentSaysSo() {
        assertEquals("Ödeme bekliyor", BookingView.statusText(ReservationStatus.ACTIVE, BigDecimal.TEN));
    }

    @Test
    void freeClosedReservationKeepsItsUsualLabel() {
        assertEquals("İptal edildi", BookingView.statusText(ReservationStatus.CANCELLED, BigDecimal.ZERO));
    }

    @Test
    void singleSeatIsShownAsItsNumber() {
        assertEquals("1", BookingView.seatText(List.of(1)));
    }

    @Test
    void seatNumbersAreListedInOrderWithoutBrackets() {
        assertEquals("3, 4, 12", BookingView.seatText(List.of(12, 3, 4)));
    }

    /** 101 koltuk; 1 ve 2 seçilmiş, 2 numara dolu. */
    private static List<BookingView.SeatGroup> groupedWithSecondSeatTaken() {
        List<EventSeat> seats = IntStream.rangeClosed(1, 101)
                .mapToObj(number -> EventSeat.available(1L, number)).toList();
        seats.get(1).assignTo(UUID.randomUUID());
        return BookingView.groupSeats(seats, List.of(1, 2));
    }
}
