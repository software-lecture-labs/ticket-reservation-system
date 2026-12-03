package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.CreateReservation;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.model.Reservation;
import jakarta.faces.application.FacesMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link BookingView} örneğinin koltuk seçimi ve rezervasyon eylemi; sunucu ve veritabanı olmadan. */
class BookingViewFlowTest {
    private static final Instant FUTURE = Instant.parse("2035-05-01T18:00:00Z");

    private final FakeWebRequest web = new FakeWebRequest();
    private final List<CreateReservation> created = new ArrayList<>();
    private UUID reservationId;
    private FakeFaces.Context faces;

    private int capacity = 100;
    private boolean inactive;
    private boolean eventMissing;
    private DomainException createFailure;
    private DomainException seatFailure;
    private List<EventSeat> seatList = List.of(EventSeat.available(7L, 1), EventSeat.available(7L, 2),
            EventSeat.available(7L, 3));

    @BeforeEach
    void setUp() {
        faces = FakeFaces.install();
    }

    @AfterEach
    void tearDown() {
        faces.close();
    }

    @Test
    void chosenSeatsReserveThemAndOpenThePaymentPage() {
        web.withValidToken().seats("3", "1", "3");
        BookingView view = view();

        String page = view.book();

        assertEquals("/odeme?faces-redirect=true&reservation=" + reservationId, page);
        assertEquals(1, created.size());
        assertEquals(List.of(1, 3), created.get(0).seatNumbers());
        assertEquals(2, created.get(0).quantity());
        assertEquals(2, view.getQuantity());
        assertEquals(7L, created.get(0).eventId());
        assertEquals("Ayşe", created.get(0).customerName());
        assertEquals("ayse@example.com", created.get(0).customerEmail());
    }

    @Test
    void seatMapEventWithoutAChosenSeatIsRefusedBeforeTheService() {
        web.withValidToken();

        assertNull(view().book());
        assertTrue(created.isEmpty());
        assertEquals(BookingView.selectionProblem(List.of()), faces.messages().get(0).getSummary());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void hugeVenuesIgnoreSeatsAndUseTheTicketCount() {
        capacity = BookingView.SEAT_MAP_LIMIT + 1;
        web.withValidToken().seats("4");
        BookingView view = view();
        view.setQuantity(3);

        view.book();

        assertFalse(view.isSeatMap());
        assertEquals(3, created.get(0).quantity());
        assertTrue(created.get(0).seatNumbers().isEmpty());
        assertTrue(view.getSeatGroups().isEmpty());
    }

    @Test
    void invalidTokenIsRejectedBeforeAnythingIsReserved() {
        web.param("csrfToken", "yanlis").seats("1");

        assertNull(view().book());
        assertTrue(created.isEmpty());
        assertEquals("Oturum belirteci geçersiz.", faces.messages().get(0).getSummary());
    }

    @Test
    void conflictFromTheServiceKeepsTheFormAndNamesSeatsThatWereTaken() {
        EventSeat taken = EventSeat.available(7L, 2);
        taken.assignTo(UUID.randomUUID());
        seatList = List.of(EventSeat.available(7L, 1), taken);
        createFailure = new DomainException(DomainException.Kind.CONFLICT, "Seçilen koltuk artık uygun değil.");
        web.withValidToken().seats("1", "2");

        assertNull(view().book());

        assertEquals("Seçilen koltuk artık uygun değil.", faces.messages().get(0).getSummary());
        assertEquals(FacesMessage.SEVERITY_WARN, faces.messages().get(1).getSeverity());
        assertEquals("Dolu olan koltuklar seçiminden çıkarıldı: 2", faces.messages().get(1).getSummary());
    }

    @Test
    void conflictWithoutTakenSeatsAddsNoSeatWarning() {
        createFailure = new DomainException(DomainException.Kind.CONFLICT, "Yeterli kontenjan yok.");
        web.withValidToken().seats("1");

        view().book();

        assertEquals(1, faces.messages().size());
    }

    @Test
    void eventIsLoadedFromThePageParameter() {
        BookingView view = view();

        assertEquals(7L, view.getEventId());
        assertEquals("Konser", view.getEvent().getTitle());
    }

    @Test
    void eventNumberFallsBackToTheHiddenFormField() {
        web.param("booking:event", "7");
        BookingView view = new BookingView(events(), reservations(), web.account(), web.request());

        assertEquals(7L, view.getEventId());
    }

    @Test
    void missingEventGivesNoEventAndNoForm() {
        eventMissing = true;
        BookingView view = view();

        assertNull(view.getEvent());
        assertFalse(view.isFormVisible());
        assertFalse(view.isSeatMap());
    }

    @Test
    void pageWithoutAnEventNumberHasNoEvent() {
        BookingView view = new BookingView(events(), reservations(), web.account(), web.request());

        assertNull(view.getEvent());
    }

    @Test
    void formIsShownWhileTheEventIsOnSale() {
        assertTrue(view().isFormVisible());
    }

    @Test
    void formIsHiddenOnceTheEventIsNoLongerOnSale() {
        inactive = true;

        assertFalse(view().isFormVisible());
    }

    @Test
    void postedFormIsAlwaysRenderedSoItsMessagesStayVisible() {
        inactive = true;
        web.method = "POST";

        assertTrue(view().isFormVisible());
    }

    @Test
    void soldOutEventIsNotOnSale() {
        Event soldOut = Event.create("Konser", "Salon", FUTURE, 1, new BigDecimal("100.00"));
        soldOut.reserve(1, Instant.parse("2030-01-01T00:00:00Z"));
        BookingView view = new BookingView(new EventService() {
            @Override
            public Event find(Long id) {
                return soldOut;
            }
        }, reservations(), web.account(), web.request());
        view.setEventId(7L);

        assertFalse(view.isFormVisible());
    }

    @Test
    void selectedSeatsAreGroupedAndPricedFromTheRequest() {
        web.seats("2", "3");
        BookingView view = view();

        assertEquals(1, view.getSeatGroups().size());
        assertEquals(List.of(2, 3), view.getSelectedSeats());
        assertEquals(new BigDecimal("200.00"), view.getSelectedTotal());
    }

    @Test
    void seatListFailureIsReportedAndLeavesNoSeats() {
        seatFailure = new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");

        assertTrue(view().getSeatGroups().isEmpty());
        assertEquals("Etkinlik bulunamadı.", faces.messages().get(0).getSummary());
    }

    @Test
    void formFieldsKeepWhatWasEntered() {
        BookingView view = view();
        view.setCustomerName("Mehmet");
        view.setCustomerEmail("m@example.com");
        view.setQuantity(4);

        assertEquals("Mehmet", view.getCustomerName());
        assertEquals("m@example.com", view.getCustomerEmail());
        assertEquals(4, view.getQuantity());
        assertEquals(web.token(), view.getCsrfToken());
    }

    private BookingView view() {
        BookingView view = new BookingView(events(), reservations(), web.account(), web.request());
        view.setEventId(7L);
        view.setCustomerName("Ayşe");
        view.setCustomerEmail("ayse@example.com");
        return view;
    }

    private EventService events() {
        Event event = Event.create("Konser", "Salon", FUTURE, capacity, new BigDecimal("100.00"));
        if (inactive) {
            event.deactivate();
        }
        return new EventService() {
            @Override
            public Event find(Long id) {
                if (eventMissing) {
                    throw new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
                }
                return event;
            }
        };
    }

    private ReservationService reservations() {
        return new ReservationService() {
            @Override
            public Reservation create(UUID userId, CreateReservation command) {
                created.add(command);
                if (createFailure != null) {
                    throw createFailure;
                }
                List<Integer> seats = command.seatNumbers().isEmpty()
                        ? IntStream.rangeClosed(1, command.quantity()).boxed().toList() : command.seatNumbers();
                Reservation reservation = Reservation.create(userId, command.eventId(), command.customerName(),
                        command.customerEmail(), command.quantity(), new BigDecimal("100.00"), Instant.now(),
                        Instant.now().plusSeconds(900), seats);
                reservationId = reservation.getId();
                return reservation;
            }

            @Override
            public List<EventSeat> listSeats(Long eventId) {
                if (seatFailure != null) {
                    throw seatFailure;
                }
                return seatList;
            }
        };
    }
}
