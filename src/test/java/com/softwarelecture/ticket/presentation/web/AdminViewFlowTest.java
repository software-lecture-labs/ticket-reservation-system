package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.EventPage;
import com.softwarelecture.ticket.application.dto.EventSearch;
import com.softwarelecture.ticket.application.dto.SaveEvent;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.VenueService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.Venue;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import jakarta.faces.application.FacesMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Yönetim sayfaları: erişim denetimi, liste ve etkinlik formu; sunucu ve veritabanı olmadan. */
class AdminViewFlowTest {
    private static final Instant FUTURE = Instant.parse("2035-05-01T18:00:00Z");

    private final FakeWebRequest web = new FakeWebRequest();
    private final List<SaveEvent> saved = new ArrayList<>();
    private FakeFaces.Context faces;

    private CurrentAccount account;
    private Event stored;
    private boolean searchFails;
    private DomainException writeFailure;
    private List<Event> inactive = List.of();

    @BeforeEach
    void setUp() {
        faces = FakeFaces.install();
        account = web.account("ADMIN");
        stored = Event.create("Konser", "Salon", FUTURE, 100, new BigDecimal("220.50"));
    }

    @AfterEach
    void tearDown() {
        faces.close();
    }

    @Test
    void visitorIsSentToLoginAndNonAdminGetsForbidden() {
        account = FakeWebRequest.visitor();
        assertEquals("/giris?faces-redirect=true", access().openPage());

        account = web.account("USER");
        assertNull(access().openPage());
        assertEquals(403, faces.errorStatus());
        assertTrue(faces.getResponseComplete());
    }

    @Test
    void adminOpensThePageAndWritesNeedAValidToken() {
        assertNull(access().openPage());
        assertEquals(0, faces.errorStatus());

        assertThrows(DomainException.class, () -> access().requireWrite());
        web.withValidToken();
        access().requireWrite();
        assertEquals(web.token(), access().getCsrfToken());
    }

    @Test
    void nonAdminCannotWriteEvenWithAValidToken() {
        account = web.account("USER");
        web.withValidToken();

        assertThrows(DomainException.class, () -> access().requireWrite());
    }

    @Test
    void listShowsActiveAndInactiveEventsWithPageCounts() {
        inactive = List.of(stored);
        AdminEventsView view = list();

        assertEquals(1, view.getItems().size());
        assertEquals(1, view.getTotalPages());
        assertEquals(1, view.getInactiveItems().size());
        assertEquals(1, view.getInactiveTotalPages());
        assertNull(view.getErrorMessage());
        assertTrue(view.isUpcoming(stored));
        assertFalse(view.isUpcoming(Event.create("Eski", "Salon", Instant.parse("2020-01-01T00:00:00Z"), 10,
                BigDecimal.TEN)));
    }

    @Test
    void failedSearchIsShownAsAnEmptyListWithTheErrorText() {
        searchFails = true;
        AdminEventsView view = list();

        assertTrue(view.getItems().isEmpty());
        assertEquals("Arama başarısız.", view.getErrorMessage());
        assertEquals(0, view.getTotalPages());
    }

    @Test
    void removingAnEventRedirectsToTheListWithItsNumber() {
        web.withValidToken().param("eventId", "7");

        String page = list().deactivate();

        assertTrue(page.startsWith("/yonetim?faces-redirect=true&removed="));
        assertEquals("Etkinlik yayından kaldırıldı: Konser", faces.messages().get(0).getSummary());
        assertTrue(faces.messagesKept());
    }

    @Test
    void removingFailsWithoutAValidTokenOrEventNumber() {
        web.param("eventId", "7");
        AdminEventsView view = list();
        view.setPage("3");

        assertEquals("/yonetim?faces-redirect=true&page=3", view.deactivate());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());

        web.withValidToken().parameters.remove("eventId");
        assertEquals("/yonetim?faces-redirect=true&page=3", view.deactivate());
        assertEquals("Geçerli bir etkinlik seçilmedi.", faces.messages().get(1).getSummary());
    }

    @Test
    void republishingReportsSuccessAndFailure() {
        web.withValidToken().param("eventId", "7");
        assertEquals("/yonetim?faces-redirect=true", list().activate());
        assertEquals("Etkinlik yeniden yayında: Konser", faces.messages().get(0).getSummary());

        writeFailure = new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
        assertEquals("/yonetim?faces-redirect=true", list().activate());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(1).getSeverity());
    }

    @Test
    void undoIsOfferedOnlyWhileTheRemovedEventIsStillUnpublished() {
        AdminEventsView view = list();
        view.setRemoved("7");
        assertNull(view.getRemovedId());
        assertEquals("7", view.getRemoved());

        writeFailure = new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
        assertEquals(7L, view.getRemovedId());

        AdminEventsView byForm = list();
        web.param("eventId", "9");
        assertEquals(9L, byForm.getRemovedId());
        web.parameters.clear();
        assertNull(list().getRemovedId());
    }

    @Test
    void pageParametersAreExposedAsGiven() {
        AdminEventsView view = list();
        view.setPage("2");
        view.setInactivePage("3");

        assertEquals("2", view.getPage());
        assertEquals("3", view.getInactivePage());
    }

    @Test
    void creatingAnEventSavesItAndReturnsToTheList() {
        web.withValidToken();
        AdminEventFormView form = form();
        fill(form);

        assertEquals("/yonetim?faces-redirect=true", form.save());
        assertEquals(1, saved.size());
        assertEquals(new BigDecimal("220.50"), saved.get(0).ticketPrice());
        assertEquals(Instant.parse("2035-05-01T15:30:00Z"), saved.get(0).startsAt());
        assertEquals("Etkinlik eklendi: Konser", faces.messages().get(0).getSummary());
    }

    @Test
    void invalidFormInputStaysOnThePageWithAnError() {
        web.withValidToken();
        AdminEventFormView form = form();
        fill(form);
        form.setPrice("1.250,00");

        assertNull(form.save());
        assertTrue(saved.isEmpty());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void editingLoadsTheStoredValuesAndSavesAnUpdate() {
        web.withValidToken();
        AdminEventFormView form = form();
        form.setId("7");

        assertNull(form.open());
        assertTrue(form.isEditing());
        assertFalse(form.isMissing());
        assertEquals("Konser", form.getTitle());
        assertEquals("220,50", form.getPrice());
        assertEquals(100, form.getCapacity());
        assertEquals("2035-05-01T21:00", form.getStartsAt());

        assertEquals("/yonetim?faces-redirect=true", form.save());
        assertEquals("Etkinlik güncellendi: Konser", faces.messages().get(0).getSummary());
    }

    @Test
    void editingAnUnknownEventShowsAMissingPageAndRefusesToSave() {
        web.withValidToken();
        AdminEventFormView form = form();
        form.setId("999");
        writeFailure = new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");

        assertNull(form.open());
        assertTrue(form.isMissing());
        assertNull(form.save());
        assertEquals("Etkinlik bulunamadı.", faces.messages().get(0).getSummary());
    }

    @Test
    void formIdFallsBackToTheHiddenFieldAndFormOpensForNewEventsOrDeniedUsers() {
        web.param("eventId", "7");
        AdminEventFormView form = form();
        assertEquals("7", form.getId());

        web.parameters.clear();
        assertFalse(form().isEditing());
        assertNull(form().open());

        account = FakeWebRequest.visitor();
        assertEquals("/giris?faces-redirect=true", form().open());
    }

    @Test
    void formExposesItsFieldsAndTheVenueChoices() {
        AdminEventFormView form = form();
        form.setCategoryId(2L);
        form.setVenueId(3L);

        assertEquals(2L, form.getCategoryId());
        assertEquals(3L, form.getVenueId());
        assertEquals(1, form.getVenues().size());
    }

    private void fill(AdminEventFormView form) {
        form.setTitle("Konser");
        form.setCategoryId(1L);
        form.setVenueId(1L);
        form.setStartsAt("2035-05-01T18:30");
        form.setCapacity(100);
        form.setPrice("220,50");
    }

    private AdminAccess access() {
        return new AdminAccess(account, web.request());
    }

    private EventService events() {
        return new EventService() {
            @Override
            public EventPage search(EventSearch search) {
                if (searchFails) {
                    throw new DomainException(DomainException.Kind.VALIDATION, "Arama başarısız.");
                }
                return new EventPage(List.of(stored), search.page(), search.size(), 1);
            }

            @Override
            public EventPage listInactive(int page, int size) {
                return new EventPage(inactive, page, size, inactive.size());
            }

            @Override
            public Event find(Long id) {
                if (writeFailure != null) {
                    throw writeFailure;
                }
                return stored;
            }

            @Override
            public Event deactivate(Long id) {
                return stored;
            }

            @Override
            public Event activate(Long id) {
                if (writeFailure != null) {
                    throw writeFailure;
                }
                return stored;
            }

            @Override
            public Event create(SaveEvent command) {
                saved.add(command);
                return stored;
            }

            @Override
            public Event update(Long id, SaveEvent command) {
                saved.add(command);
                return stored;
            }
        };
    }

    private AdminEventsView list() {
        return new AdminEventsView(events(), access(), web.request());
    }

    private AdminEventFormView form() {
        VenueService venues = new VenueService() {
            @Override
            public List<Venue> listAll() {
                return List.of(Venue.create("Salon", "Ankara", "Adres 1"));
            }
        };
        return new AdminEventFormView(events(), venues, access(), web.request());
    }
}
