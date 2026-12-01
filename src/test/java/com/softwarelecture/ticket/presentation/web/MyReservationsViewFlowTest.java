package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.application.dto.ReservationPage;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.PaymentOverviewService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import jakarta.faces.application.FacesMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link MyReservationsView} listesi ve iptal/iade eylemleri; sunucu ve veritabanı olmadan. */
class MyReservationsViewFlowTest {
    private final FakeWebRequest web = new FakeWebRequest();
    private final UUID id = UUID.randomUUID();
    private FakeFaces.Context faces;

    private boolean listFails;
    private boolean eventMissing;
    private int eventLookups;
    private DomainException actionFailure;
    private RefundStatus refund;
    private boolean overviewFails;

    @BeforeEach
    void setUp() {
        faces = FakeFaces.install();
    }

    @AfterEach
    void tearDown() {
        faces.close();
    }

    @Test
    void listShowsTheOwnersReservationsWithPageCount() {
        MyReservationsView view = view();

        assertEquals(1, view.getItems().size());
        assertEquals(1, view.getTotalPages());
        assertNull(view.getErrorMessage());
        assertEquals(1, view.getPageNumber());
    }

    @Test
    void failedListingShowsAnEmptyListWithTheErrorText() {
        listFails = true;
        MyReservationsView view = view();

        assertTrue(view.getItems().isEmpty());
        assertEquals("Liste okunamadı.", view.getErrorMessage());
        assertEquals(0, view.getTotalPages());
    }

    @Test
    void pageNumbersStartAtOneAndBadValuesFallBackToTheFirstPage() {
        MyReservationsView view = view();
        for (String value : new String[] {null, "abc", "0", "-2", String.valueOf(Integer.MAX_VALUE)}) {
            view.setPage(value);
            assertEquals(1, view.getPageNumber());
        }
        view.setPage("4");
        assertEquals(4, view.getPageNumber());
        assertEquals("4", view.getPage());
    }

    @Test
    void cancellingReportsTheResultAndReturnsToTheSamePage() {
        web.withValidToken().param("reservationId", id.toString());
        MyReservationsView view = view();
        view.setPage("2");

        assertEquals("/rezervasyonlarim?faces-redirect=true&page=2", view.cancel());
        assertEquals("İptal sonucu", faces.messages().get(0).getSummary());
        assertTrue(faces.messagesKept());
    }

    @Test
    void retryingARefundReportsTheResult() {
        web.withValidToken().param("reservationId", id.toString());

        assertEquals("/rezervasyonlarim?faces-redirect=true&page=1", view().retryRefund());
        assertEquals("İade sonucu", faces.messages().get(0).getSummary());
    }

    @Test
    void actionsWithAnInvalidTokenOrBrokenNumberOnlyShowAnError() {
        web.param("csrfToken", "yanlis").param("reservationId", id.toString());
        MyReservationsView view = view();
        view.cancel();
        view.retryRefund();
        assertEquals(2, faces.messages().size());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());

        web.withValidToken().param("reservationId", "bozuk");
        view.cancel();
        assertEquals("Geçerli bir rezervasyon numarası gerekli.", faces.messages().get(2).getSummary());
    }

    @Test
    void failureFromTheServiceIsShownAsAnError() {
        actionFailure = new DomainException(DomainException.Kind.CONFLICT, "İptal edilemez.");
        web.withValidToken().param("reservationId", id.toString());

        view().cancel();

        assertEquals("İptal edilemez.", faces.messages().get(0).getSummary());
    }

    @Test
    void missingReservationNumberIsRejected() {
        web.withValidToken();

        view().cancel();

        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void refundButtonIsOnlyOfferedForReservationsAwaitingARefund() {
        MyReservationsView view = view();
        assertNull(view.refundActionLabel(reservation(ReservationStatus.CONFIRMED)));

        refund = RefundStatus.DECLINED;
        assertEquals("İadeyi tekrar dene", view.refundActionLabel(reservation(ReservationStatus.REFUND_PENDING)));

        overviewFails = true;
        assertNull(view.refundActionLabel(reservation(ReservationStatus.REFUND_PENDING)));
    }

    @Test
    void eventsAreLookedUpOnceEvenWhenInactiveAndMissingOnesGiveNull() {
        MyReservationsView view = view();

        Event first = view.event(7L);
        assertSame(first, view.event(7L));
        assertEquals(1, eventLookups);

        eventMissing = true;
        assertNull(view.event(8L));
    }

    @Test
    void labelsFollowTheReservationState() {
        MyReservationsView view = view();

        assertEquals("Ödeme bekliyor", view.statusLabel(ReservationStatus.ACTIVE));
        assertEquals("Onay bekliyor", view.statusLabelFor(reservation(ReservationStatus.ACTIVE, BigDecimal.ZERO)));
        assertEquals("Ödeme bekliyor", view.statusLabelFor(reservation(ReservationStatus.ACTIVE)));
        assertTrue(view.isCancellable(ReservationStatus.ACTIVE));
        assertTrue(view.isCancellable(ReservationStatus.CONFIRMED));
        assertFalse(view.isCancellable(ReservationStatus.EXPIRED));
        assertEquals("3, 5", view.seatLabel(List.of(5, 3)));
        assertEquals(web.token(), view.getCsrfToken());
    }

    @Test
    void paymentLinkNamesFollowTheReservationState() {
        MyReservationsView view = view();

        assertEquals("Ödemeye geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE)));
        assertEquals("Onaya geç", view.paymentLinkLabel(reservation(ReservationStatus.ACTIVE, BigDecimal.ZERO)));
        assertEquals("Biletimi gör", view.paymentLinkLabel(reservation(ReservationStatus.CONFIRMED)));
        assertNull(view.paymentLinkLabel(reservation(ReservationStatus.CANCELLED)));
    }

    private MyReservationsView view() {
        EventService events = new EventService() {
            @Override
            public Event findIncludingInactive(Long eventId) {
                eventLookups++;
                if (eventMissing) {
                    throw new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
                }
                return Event.create("Konser", "Salon", Instant.parse("2035-05-01T18:00:00Z"), 10, BigDecimal.TEN);
            }
        };
        ReservationService reservations = new ReservationService() {
            @Override
            public ReservationPage listMine(UUID userId, int page, int size) {
                if (listFails) {
                    throw new DomainException(DomainException.Kind.VALIDATION, "Liste okunamadı.");
                }
                return new ReservationPage(List.of(reservation(ReservationStatus.ACTIVE)), page, size, 1);
            }
        };
        PaymentOverviewService overviews = new PaymentOverviewService() {
            @Override
            public PaymentOverview find(UUID userId, UUID reservationId) {
                if (overviewFails) {
                    throw new DomainException(DomainException.Kind.NOT_FOUND, "Bulunamadı.");
                }
                return new PaymentOverview(UUID.randomUUID(), PaymentStatus.APPROVED, null, refund, 0, 0);
            }
        };
        CancellationFlow cancellations = new CancellationFlow() {
            @Override
            public PaymentView.Notice cancel(UUID userId, UUID reservationId) {
                fail();
                return new PaymentView.Notice(FacesMessage.SEVERITY_INFO, "İptal sonucu");
            }

            @Override
            public PaymentView.Notice refund(UUID userId, UUID reservationId) {
                fail();
                return new PaymentView.Notice(FacesMessage.SEVERITY_INFO, "İade sonucu");
            }

            private void fail() {
                if (actionFailure != null) {
                    throw actionFailure;
                }
            }
        };
        return new MyReservationsView(events, reservations, web.account(), web.request(), overviews, cancellations);
    }

    private Reservation reservation(ReservationStatus status) {
        return reservation(status, new BigDecimal("100.00"));
    }

    private Reservation reservation(ReservationStatus status, BigDecimal price) {
        return new Reservation() {
            @Override
            public UUID getId() { return id; }

            @Override
            public ReservationStatus getStatus() { return status; }

            @Override
            public BigDecimal getTotalPrice() { return price; }
        };
    }
}
