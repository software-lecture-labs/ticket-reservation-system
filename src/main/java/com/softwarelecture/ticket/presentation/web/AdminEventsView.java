package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.EventPage;
import com.softwarelecture.ticket.application.dto.EventSearch;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;

/**
 * Yönetim listesi: yayındaki ve tarihi gelmemiş etkinliklerin altında pasif etkinlikler ayrıca sayfalanır;
 * yayından kaldırılan etkinlik oradan yeniden yayınlanabilir.
 */
@Named
@RequestScoped
public class AdminEventsView {
    static final int PAGE_SIZE = 10;
    private static final String LIST = "/yonetim?faces-redirect=true";

    private EventService events;
    private AdminAccess access;
    private HttpServletRequest request;

    private String page;
    private String removed;
    private EventPage result;
    private int loadedPage;
    private String errorMessage;
    private String inactivePage;
    private EventPage inactiveResult;
    private int loadedInactivePage;

    protected AdminEventsView() {
        // CDI proxy constructor.
    }

    @Inject
    public AdminEventsView(EventService events, AdminAccess access, HttpServletRequest request) {
        this.events = events;
        this.access = access;
        this.request = request;
    }

    private EventPage loadResult() {
        int number = getPageNumber();
        if (result == null || loadedPage != number) {
            loadedPage = number;
            errorMessage = null;
            try {
                result = events.search(new EventSearch(null, null, null, null, null, number - 1, PAGE_SIZE));
            } catch (DomainException exception) {
                errorMessage = exception.getMessage();
                result = new EventPage(List.of(), 0, PAGE_SIZE, 0);
            }
        }
        return result;
    }

    private EventPage loadInactive() {
        int number = getInactivePageNumber();
        if (inactiveResult == null || loadedInactivePage != number) {
            loadedInactivePage = number;
            inactiveResult = events.listInactive(number - 1, PAGE_SIZE);
        }
        return inactiveResult;
    }

    public String deactivate() {
        try {
            access.requireWrite();
            Event event = events.deactivate(postedEventId());
            message(FacesMessage.SEVERITY_INFO, "Etkinlik yayından kaldırıldı: " + event.getTitle());
            return LIST + "&removed=" + event.getId();
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
            return LIST + "&page=" + getPageNumber();
        }
    }

    public String activate() {
        try {
            access.requireWrite();
            Event event = events.activate(postedEventId());
            message(FacesMessage.SEVERITY_INFO, "Etkinlik yeniden yayında: " + event.getTitle());
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
        }
        return LIST;
    }

    /**
     * "Geri al" yalnız etkinlik hâlâ yayında değilken gösterilir. Gönderim sırasında adres değeri henüz
     * atanmamış olur ve çizilmeyen formun eylemi çalışmaz; bu yüzden numara gönderilen alandan da okunur.
     */
    public Long getRemovedId() {
        Long id = EventDetailView.parseId(removed != null ? removed : request.getParameter("eventId"));
        if (id == null) {
            return null;
        }
        try {
            events.find(id);
            return null;
        } catch (DomainException exception) {
            return id;
        }
    }

    private Long postedEventId() {
        Long id = EventDetailView.parseId(request.getParameter("eventId"));
        if (id == null) {
            throw new DomainException(DomainException.Kind.VALIDATION, "Geçerli bir etkinlik seçilmedi.");
        }
        return id;
    }

    private static void message(FacesMessage.Severity severity, String text) {
        FacesContext context = FacesContext.getCurrentInstance();
        context.addMessage(null, new FacesMessage(severity, text, null));
        context.getExternalContext().getFlash().setKeepMessages(true);
    }

    public List<Event> getItems() { return loadResult().items(); }

    public String getErrorMessage() {
        loadResult();
        return errorMessage;
    }

    public List<Event> getInactiveItems() { return loadInactive().items(); }

    /**
     * Tarihi geçmiş etkinlik yeniden yayınlansa da katalogda görünmediği için düğme gösterilmez. Liste en
     * ileri tarihten geriye sıralıdır; gönderim sırasında henüz ilk sayfa okunurken de düğmeli satır
     * düğmeli kalır ve eylem çalışır.
     */
    public boolean isUpcoming(Event event) {
        return event.getStartsAt().isAfter(Instant.now());
    }

    /** Ekranda sayfalar 1'den başlar; bozuk veya aşırı büyük değer ilk sayfa sayılır. */
    public int getPageNumber() { return parsePage(page); }

    public int getInactivePageNumber() { return parsePage(inactivePage); }

    private static int parsePage(String value) {
        try {
            int number = value == null ? 1 : Integer.parseInt(value);
            return number < 1 || number > Integer.MAX_VALUE / PAGE_SIZE ? 1 : number;
        } catch (NumberFormatException exception) {
            return 1;
        }
    }

    public long getTotalPages() { return pageCount(loadResult()); }

    public long getInactiveTotalPages() { return pageCount(loadInactive()); }

    private static long pageCount(EventPage events) {
        return (events.totalElements() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    public String getInactivePage() { return inactivePage; }
    public void setInactivePage(String inactivePage) { this.inactivePage = inactivePage; }
    public String getPage() { return page; }
    public void setPage(String page) { this.page = page; }
    public String getRemoved() { return removed; }
    public void setRemoved(String removed) { this.removed = removed; }
}
