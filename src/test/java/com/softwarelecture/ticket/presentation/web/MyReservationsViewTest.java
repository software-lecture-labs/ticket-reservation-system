package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyReservationsViewTest {
    private final MyReservationsView view = new MyReservationsView();

    @Test
    void everyStatusHasATurkishLabel() {
        assertEquals(List.of("Ödeme bekliyor", "Onaylandı", "İptal edildi", "Süresi doldu",
                        "İade bekleniyor", "İade edildi"),
                Stream.of(ReservationStatus.values()).map(view::statusLabel).toList());
    }

    @Test
    void onlyActiveAndConfirmedReservationsOfferCancellation() {
        assertTrue(view.isCancellable(ReservationStatus.ACTIVE));
        assertTrue(view.isCancellable(ReservationStatus.CONFIRMED));
        assertFalse(view.isCancellable(ReservationStatus.CANCELLED));
        assertFalse(view.isCancellable(ReservationStatus.EXPIRED));
        assertFalse(view.isCancellable(ReservationStatus.REFUND_PENDING));
        assertFalse(view.isCancellable(ReservationStatus.REFUNDED));
    }

    @Test
    void paymentLinkMatchesTheReservationState() {
        assertEquals("Ödemeye geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE, BigDecimal.TEN)));
        assertEquals("Onaya geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE, BigDecimal.ZERO)));
        assertEquals("Biletimi gör",
                view.paymentLinkLabel(reservation(ReservationStatus.CONFIRMED, BigDecimal.TEN)));
        assertNull(view.paymentLinkLabel(reservation(ReservationStatus.CANCELLED, BigDecimal.TEN)));
        assertNull(view.paymentLinkLabel(reservation(ReservationStatus.REFUND_PENDING, BigDecimal.TEN)));
    }

    private static Reservation reservation(ReservationStatus status, BigDecimal totalPrice) {
        return new Reservation() {
            @Override
            public ReservationStatus getStatus() { return status; }

            @Override
            public BigDecimal getTotalPrice() { return totalPrice; }
        };
    }

    @Test
    void invalidPageNumbersFallBackToTheFirstPage() {
        for (String value : new String[] {null, "abc", "0", "-3", String.valueOf(Integer.MAX_VALUE)}) {
            view.setPage(value);
            assertEquals(1, view.getPageNumber());
        }
        view.setPage("3");
        assertEquals(3, view.getPageNumber());
    }

    @Test
    void onlyUuidsAreAcceptedAsReservationReferences() {
        UUID id = UUID.randomUUID();
        assertEquals(id, MyReservationsView.parseReference(id.toString()));
        assertThrows(DomainException.class, () -> MyReservationsView.parseReference(null));
        assertThrows(DomainException.class, () -> MyReservationsView.parseReference("abc"));
    }

    @Test
    void seatsAreListedInOrder() {
        assertEquals("2, 7, 11", view.seatLabel(List.of(11, 2, 7)));
    }
}
