package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Liste sayfasının kendi kuralları. Durum metni ve koltuk biçimi {@link BookingView} kurallarıdır; burada yalnız
 * o kuralların kullanıldığı denetlenir, metinler {@link BookingViewTest} içinde sınanır.
 */
class MyReservationsViewTest {
    private final MyReservationsView view = new MyReservationsView();

    @ParameterizedTest
    @EnumSource(ReservationStatus.class)
    void statusLabelUsesTheSharedStatusText(ReservationStatus status) {
        assertEquals(BookingView.statusText(status), view.statusLabel(status));
    }

    @Test
    void statusLabelForAReservationTakesItsPriceIntoAccount() {
        assertEquals(BookingView.statusText(ReservationStatus.ACTIVE, BigDecimal.ZERO),
                view.statusLabelFor(reservation(ReservationStatus.ACTIVE, BigDecimal.ZERO)));
    }

    @Test
    void seatLabelUsesTheSharedSeatText() {
        List<Integer> seats = List.of(11, 2, 7);

        assertEquals(BookingView.seatText(seats), view.seatLabel(seats));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = {"ACTIVE", "CONFIRMED"})
    void activeAndConfirmedReservationsOfferCancellation(ReservationStatus status) {
        assertTrue(view.isCancellable(status));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = {"ACTIVE", "CONFIRMED"}, mode = EnumSource.Mode.EXCLUDE)
    void closedReservationsOfferNoCancellation(ReservationStatus status) {
        assertFalse(view.isCancellable(status));
    }

    @Test
    void unpaidReservationLinksToPayment() {
        assertEquals("Ödemeye geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE, BigDecimal.TEN)));
    }

    @Test
    void freeReservationLinksToApproval() {
        assertEquals("Onaya geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE, BigDecimal.ZERO)));
    }

    @Test
    void confirmedReservationLinksToTheTicket() {
        assertEquals("Biletimi gör", view.paymentLinkLabel(reservation(ReservationStatus.CONFIRMED, BigDecimal.TEN)));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = {"CANCELLED", "REFUND_PENDING"})
    void closedReservationHasNoPaymentLink(ReservationStatus status) {
        assertNull(view.paymentLinkLabel(reservation(status, BigDecimal.TEN)));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"abc", "0", "-3", "2147483647"})
    void invalidPageNumbersFallBackToTheFirstPage(String value) {
        view.setPage(value);

        assertEquals(1, view.getPageNumber());
    }

    @Test
    void validPageNumberIsUsed() {
        view.setPage("3");

        assertEquals(3, view.getPageNumber());
    }

    @Test
    void reservationReferenceIsReadAsAUuid() {
        UUID id = UUID.randomUUID();

        assertEquals(id, MyReservationsView.parseReference(id.toString()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "abc")
    void onlyUuidsAreAcceptedAsReservationReferences(String value) {
        assertThrows(DomainException.class, () -> MyReservationsView.parseReference(value));
    }

    private static Reservation reservation(ReservationStatus status, BigDecimal totalPrice) {
        return new Reservation() {
            @Override
            public ReservationStatus getStatus() { return status; }

            @Override
            public BigDecimal getTotalPrice() { return totalPrice; }
        };
    }
}
