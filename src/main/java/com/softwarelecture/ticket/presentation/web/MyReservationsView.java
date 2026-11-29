package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.ReservationPage;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.PaymentOverviewService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** "Rezervasyonlarım" sayfası. Listeleme ve iptal kuralları rezervasyon servisindedir. */
@Named
@RequestScoped
public class MyReservationsView {
    static final int PAGE_SIZE = 10;

    private EventService events;
    private ReservationService reservations;
    private CurrentAccount account;
    private HttpServletRequest request;
    private PaymentOverviewService overviews;
    private CancellationFlow cancellations;

    private final Map<Long, Event> eventCache = new HashMap<>();
    private String page;
    private ReservationPage result;
    private int loadedPage;
    private String errorMessage;

    protected MyReservationsView() {
        // CDI proxy constructor.
    }

    @Inject
    public MyReservationsView(EventService events, ReservationService reservations, CurrentAccount account,
                              HttpServletRequest request, PaymentOverviewService overviews,
                              CancellationFlow cancellations) {
        this.events = events;
        this.reservations = reservations;
        this.account = account;
        this.request = request;
        this.overviews = overviews;
        this.cancellations = cancellations;
    }

    /** Sayfa numarası istek içinde sonradan atanabildiği için önbellek numarayla birlikte tutulur. */
    private ReservationPage loadResult() {
        int number = getPageNumber();
        if (result == null || loadedPage != number) {
            loadedPage = number;
            errorMessage = null;
            try {
                result = reservations.listMine(account.require().id(), number - 1, PAGE_SIZE);
            } catch (DomainException exception) {
                errorMessage = exception.getMessage();
                result = new ReservationPage(List.of(), 0, PAGE_SIZE, 0);
            }
        }
        return result;
    }

    /**
     * İptal edilecek kayıt satır sırasından değil, gönderilen formdaki numaradan okunur; liste bu arada
     * değişse bile başka bir rezervasyon iptal edilmez. Sonuç yönlendirmeden sonra gösterilir.
     */
    public String cancel() {
        try {
            UUID owner = formOwner();
            show(cancellations.cancel(owner, parseReference(request.getParameter("reservationId"))).notice());
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
        }
        return listPage();
    }

    /** İade bekleyen kayıt için iadeyi yeniden ister. Kayıt numarası formdan okunur. */
    public String retryRefund() {
        try {
            UUID owner = formOwner();
            show(cancellations.refund(owner, parseReference(request.getParameter("reservationId"))));
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
        }
        return listPage();
    }

    /** İade bekleyen kayıtta gösterilecek düğmenin adı; düğme gerekmiyorsa null. */
    public String refundActionLabel(Reservation reservation) {
        if (reservation.getStatus() != ReservationStatus.REFUND_PENDING) {
            return null;
        }
        try {
            return CancellationFlow.retryLabel(
                    overviews.find(account.require().id(), reservation.getId()).refund());
        } catch (DomainException exception) {
            return null;
        }
    }

    private UUID formOwner() {
        UUID owner = account.require().id();
        if (!SessionCsrf.accepts(request.getSession(false), request.getParameter("csrfToken"))) {
            throw new DomainException(DomainException.Kind.CSRF, "Oturum belirteci geçersiz. Sayfayı yenileyin.");
        }
        return owner;
    }

    private String listPage() {
        return "/rezervasyonlarim?faces-redirect=true&page=" + getPageNumber();
    }

    private static void show(PaymentView.Notice notice) {
        message(notice.severity(), notice.text());
    }

    static UUID parseReference(String value) {
        if (value == null) {
            throw invalidReference();
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw invalidReference();
        }
    }

    private static DomainException invalidReference() {
        return new DomainException(DomainException.Kind.VALIDATION, "Geçerli bir rezervasyon numarası gerekli.");
    }

    /** Yayından kalkmış etkinlik de döner; kullanıcı kendi rezervasyonunda görür. Bulunamazsa null. */
    public Event event(Long id) {
        return eventCache.computeIfAbsent(id, key -> {
            try {
                return events.findIncludingInactive(key);
            } catch (DomainException exception) {
                return null;
            }
        });
    }

    public String statusLabel(ReservationStatus status) {
        return BookingView.statusText(status);
    }

    public String statusLabelFor(Reservation reservation) {
        return BookingView.statusText(reservation.getStatus(), reservation.getTotalPrice());
    }

    /** Yalnız düğmenin görünürlüğünü belirler; iptale izin verme kararı sunucudaki kurallardadır. */
    public boolean isCancellable(ReservationStatus status) {
        return status == ReservationStatus.ACTIVE || status == ReservationStatus.CONFIRMED;
    }

    /** Ödeme sayfasına giden bağlantının adı; bu kayıt için bağlantı yoksa null. */
    public String paymentLinkLabel(Reservation reservation) {
        if (reservation.getStatus() == ReservationStatus.ACTIVE) {
            return reservation.getTotalPrice().signum() == 0 ? "Onaya geç" : "Ödemeye geç";
        }
        return reservation.getStatus() == ReservationStatus.CONFIRMED ? "Biletimi gör" : null;
    }

    public String seatLabel(List<Integer> seats) {
        return BookingView.seatText(seats);
    }

    public String getCsrfToken() {
        return SessionCsrf.token(request.getSession());
    }

    public List<Reservation> getItems() { return loadResult().items(); }

    public String getErrorMessage() {
        loadResult();
        return errorMessage;
    }

    /** Ekranda sayfalar 1'den başlar; bozuk veya aşırı büyük değer ilk sayfa sayılır. */
    public int getPageNumber() {
        try {
            int number = page == null ? 1 : Integer.parseInt(page);
            return number < 1 || number > Integer.MAX_VALUE / PAGE_SIZE ? 1 : number;
        } catch (NumberFormatException exception) {
            return 1;
        }
    }

    public long getTotalPages() {
        return (loadResult().totalElements() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    private static void message(FacesMessage.Severity severity, String text) {
        FacesContext context = FacesContext.getCurrentInstance();
        context.addMessage(null, new FacesMessage(severity, text, null));
        context.getExternalContext().getFlash().setKeepMessages(true);
    }

    public String getPage() { return page; }
    public void setPage(String page) { this.page = page; }
}
