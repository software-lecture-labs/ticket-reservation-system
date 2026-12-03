package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.CheckoutResult;
import com.softwarelecture.ticket.application.dto.CheckoutResult.TicketInfo;
import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.application.service.CheckoutService;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link PaymentView} örneğinin sayfa durumu ve form eylemleri; sunucu ve veritabanı olmadan. */
class PaymentViewFlowTest {
    private static final Instant STARTS = Instant.parse("2030-12-22T22:30:00Z");

    private final FakeWebRequest web = new FakeWebRequest();
    private final UUID id = UUID.randomUUID();
    private final List<String> keys = new ArrayList<>();
    private FakeFaces.Context faces;

    private ReservationStatus status = ReservationStatus.ACTIVE;
    private BigDecimal total = new BigDecimal("150.00");
    private Instant expires = Instant.parse("2030-12-01T10:15:00Z");
    private PaymentOverview overview = new PaymentOverview(null, null, null, null, 0, 0);
    private CheckoutResult checkoutResult;
    private ReservationStatus statusAfterCancel = ReservationStatus.CANCELLED;
    private boolean missing;

    @BeforeEach
    void setUp() {
        faces = FakeFaces.install();
        checkoutResult = new CheckoutResult(UUID.randomUUID(), PaymentStatus.APPROVED, true,
                Optional.of(new TicketInfo(UUID.randomUUID(), "abcdefghij", STARTS)));
    }

    @AfterEach
    void tearDown() {
        faces.close();
    }

    @Test
    void unknownReservationShowsTheMissingScreenWithoutDetails() {
        missing = true;
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals(PaymentView.Screen.MISSING, view.getScreen());
        assertEquals("Rezervasyon bulunamadı", view.getHeading());
        assertFalse(view.isFormVisible());
        assertFalse(view.isFree());
        assertNull(view.getBooking());
        assertNull(view.getEvent());
        assertNull(view.getEventDate());
        assertNull(view.getEventTime());
        assertNull(view.getDeadline());
        assertNull(view.getDeadlineText());
        assertNull(view.getCompensationText());
        assertTrue(view.getSeatNumbers().isEmpty());
        assertTrue(view.getTicketCodeGroups().isEmpty());
    }

    @Test
    void reservationNumberIsReadFromTheFormWhenThePageParameterIsNotSetYet() {
        web.param("reservationId", id.toString());

        assertEquals(PaymentView.Screen.PAY, view().getScreen());
    }

    @Test
    void invalidReservationNumberShowsTheMissingScreen() {
        PaymentView view = view();
        view.setReservation("bozuk");

        assertEquals(PaymentView.Screen.MISSING, view.getScreen());
    }

    @Test
    void unpaidReservationShowsThePaymentFormWithEventAndDeadline() {
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals(PaymentView.Screen.PAY, view.getScreen());
        assertEquals("Ödeme", view.getHeading());
        assertTrue(view.isFormVisible());
        assertFalse(view.isFree());
        assertEquals(id.toString(), view.getReservation());
        assertEquals(id, view.getBooking().getId());
        assertEquals(List.of(3, 8, 12), view.getSeatNumbers());
        assertEquals(PaymentView.formatDay(STARTS), view.getEventDate());
        assertEquals(PaymentView.formatClock(STARTS), view.getEventTime());
        assertEquals(expires.toString(), view.getDeadline());
        assertEquals(BookingView.formatTime(expires), view.getDeadlineText());
        assertEquals(overview, view.getOverview());
        assertEquals(web.token(), view.getCsrfToken());
    }

    @Test
    void freeReservationIsConfirmedNotPaid() {
        total = BigDecimal.ZERO;
        PaymentView view = view();
        view.setReservation(id.toString());

        assertTrue(view.isFree());
        assertEquals("Bilet onayı", view.getHeading());
    }

    @Test
    void reservationWithoutADeadlineHasNoDeadlineText() {
        expires = null;
        PaymentView view = view();
        view.setReservation(id.toString());

        assertNull(view.getDeadline());
        assertNull(view.getDeadlineText());
    }

    @Test
    void confirmedReservationShowsTheTicketCodeInGroups() {
        status = ReservationStatus.CONFIRMED;
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.APPROVED,
                new TicketInfo(UUID.randomUUID(), "abcdefghij", STARTS), null, 0, 0);
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals(PaymentView.Screen.TICKET, view.getScreen());
        assertEquals("Biletin hazır", view.getHeading());
        assertEquals(PaymentView.codeGroups("abcdefghij"), view.getTicketCodeGroups());
        assertFalse(view.isFormVisible());
    }

    @Test
    void unsettledChargeWaitsWithoutAForm() {
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.PENDING, null, null, 0, 0);
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals("Ödeme sonucu bekleniyor", view.getHeading());
        assertFalse(view.isFormVisible());
    }

    @Test
    void unsettledChargeStillRendersAPostedFormSoItsMessagesStayVisible() {
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.PENDING, null, null, 0, 0);
        web.method = "POST";
        PaymentView view = view();
        view.setReservation(id.toString());

        assertTrue(view.isFormVisible());
    }

    @Test
    void chargeNeedingCompensationExplainsTheRefundAndOffersARetry() {
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.COMPENSATION_REQUIRED, null, null, 0, 0);
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals("Rezervasyon onaylanamadı", view.getHeading());
        assertEquals(PaymentView.compensationText(null), view.getCompensationText());
        assertTrue(view.isFormVisible());
    }

    @Test
    void completedCompensationOffersNoRetry() {
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.COMPENSATION_REQUIRED, null,
                RefundStatus.COMPLETED, 0, 0);
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals(PaymentView.compensationText(RefundStatus.COMPLETED), view.getCompensationText());
        assertFalse(view.isFormVisible());
    }

    @Test
    void closedReservationShowsItsStatusAsTheHeading() {
        status = ReservationStatus.EXPIRED;
        PaymentView view = view();
        view.setReservation(id.toString());

        assertEquals(PaymentView.Screen.CLOSED, view.getScreen());
        assertEquals(BookingView.statusText(ReservationStatus.EXPIRED), view.getHeading());
    }

    @Test
    void successfulPaymentAnnouncesTheTicketAndReturnsToTheSamePage() {
        web.withValidToken().param("reservationId", id.toString()).param("attempt", "0");

        String page = view().pay();

        assertEquals("/odeme?faces-redirect=true&reservation=" + id, page);
        assertEquals(List.of(PaymentView.paymentKey(id, 0)), keys);
        assertEquals(PaymentView.notice(PaymentStatus.APPROVED, true, false).text(), faces.messages().get(0).getSummary());
        assertEquals(FacesMessage.SEVERITY_INFO, faces.messages().get(0).getSeverity());
        assertTrue(faces.messagesKept());
    }

    @Test
    void freeReservationIsAnnouncedAsConfirmedTicket() {
        total = BigDecimal.ZERO;
        web.withValidToken().param("reservationId", id.toString()).param("attempt", "0");

        view().pay();

        assertEquals(PaymentView.notice(PaymentStatus.APPROVED, true, true).text(), faces.messages().get(0).getSummary());
    }

    @Test
    void approvalWithoutATicketAddsNoMessage() {
        checkoutResult = new CheckoutResult(UUID.randomUUID(), PaymentStatus.APPROVED, true, Optional.empty());
        web.withValidToken().param("reservationId", id.toString()).param("attempt", "0");

        view().pay();

        assertTrue(faces.messages().isEmpty());
    }

    @Test
    void declinedPaymentIsReportedAsAnError() {
        checkoutResult = new CheckoutResult(UUID.randomUUID(), PaymentStatus.DECLINED, true, Optional.empty());
        web.withValidToken().param("reservationId", id.toString()).param("attempt", "0");

        view().pay();

        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void paymentWithAnInvalidTokenIsRejectedBeforeAnyChargeStarts() {
        web.param("csrfToken", "yanlis").param("reservationId", id.toString()).param("attempt", "0");

        String page = view().pay();

        assertEquals("/odeme?faces-redirect=true&reservation=" + id, page);
        assertTrue(keys.isEmpty());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void paymentWithAnAttemptThatWasNeverIssuedIsRejected() {
        web.withValidToken().param("reservationId", id.toString()).param("attempt", "5");

        view().pay();

        assertTrue(keys.isEmpty());
        assertEquals("Ödeme formu geçersiz. Sayfayı yenileyin.", faces.messages().get(0).getSummary());
    }

    @Test
    void paymentWithABrokenReservationNumberGoesBackToTheReservationList() {
        web.withValidToken().param("reservationId", "bozuk").param("attempt", "0");

        assertEquals("/rezervasyonlarim?faces-redirect=true", view().pay());
        assertTrue(keys.isEmpty());
    }

    @Test
    void givingUpAnUnpaidReservationCancelsItAndReturnsToTheEvent() {
        web.withValidToken().param("reservationId", id.toString());

        String page = view().giveUp();

        assertEquals("/bilet?faces-redirect=true&event=7", page);
        assertEquals(BookingView.cancellationMessage(ReservationStatus.CANCELLED),
                faces.messages().get(0).getSummary());
    }

    @Test
    void givingUpIsRefusedOnceTheReservationNoLongerAwaitsPayment() {
        status = ReservationStatus.CONFIRMED;
        overview = new PaymentOverview(UUID.randomUUID(), PaymentStatus.APPROVED, null, null, 0, 0);
        web.withValidToken().param("reservationId", id.toString());

        String page = view().giveUp();

        assertEquals("/odeme?faces-redirect=true&reservation=" + id, page);
        assertEquals(FacesMessage.SEVERITY_WARN, faces.messages().get(0).getSeverity());
        assertEquals("Rezervasyonun durumu değişti; iptal edilmedi.", faces.messages().get(0).getSummary());
    }

    @Test
    void givingUpWithAnInvalidTokenChangesNothing() {
        web.param("csrfToken", "yanlis").param("reservationId", id.toString());

        String page = view().giveUp();

        assertEquals("/odeme?faces-redirect=true&reservation=" + id, page);
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    private PaymentView view() {
        Event event = Event.create("Konser", "Salon", STARTS, 100, new BigDecimal("150.00"));
        Reservation reservation = reservation(status);
        EventService events = new EventService() {
            @Override
            public Event findIncludingInactive(Long eventId) {
                return event;
            }
        };
        ReservationService reservations = new ReservationService() {
            @Override
            public Reservation find(UUID userId, UUID reservationId) {
                if (missing) {
                    throw new DomainException(DomainException.Kind.NOT_FOUND, "Rezervasyon bulunamadı.");
                }
                return reservation;
            }

            @Override
            public Reservation cancel(UUID userId, UUID reservationId) {
                return reservation(statusAfterCancel);
            }
        };
        CheckoutService checkout = new CheckoutService() {
            @Override
            public CheckoutResult checkout(UUID userId, UUID reservationId, String idempotencyKey) {
                keys.add(idempotencyKey);
                return checkoutResult;
            }
        };
        PaymentOverviewService overviews = new PaymentOverviewService() {
            @Override
            public PaymentOverview find(UUID userId, UUID reservationId) {
                return overview;
            }
        };
        return new PaymentView(events, reservations, checkout, overviews, web.account(), web.request());
    }

    private Reservation reservation(ReservationStatus current) {
        BigDecimal price = total;
        Instant deadline = expires;
        return new Reservation() {
            @Override
            public UUID getId() { return id; }

            @Override
            public Long getEventId() { return 7L; }

            @Override
            public ReservationStatus getStatus() { return current; }

            @Override
            public BigDecimal getTotalPrice() { return price; }

            @Override
            public Instant getExpiresAt() { return deadline; }

            @Override
            public List<Integer> getSeatNumbers() { return List.of(12, 3, 8); }
        };
    }
}
