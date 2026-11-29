package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.CheckoutResult;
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
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Ödeme ve bilet sayfası. Tahsilat, onay ve bilet üretimi uygulama servislerindedir; bu sınıf yalnız hangi
 * ekranın gösterileceğini seçer ve işlem anahtarını belirler.
 */
@Named
@RequestScoped
public class PaymentView {
    private static final String RESERVATION_FIELD = "reservationId";
    private static final String PAGE = "/odeme?faces-redirect=true&reservation=";
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", Locale.forLanguageTag("tr-TR"));
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final int CODE_GROUP = 4;

    /** Sayfanın gösterebileceği durumlar. */
    public enum Screen { PAY, TICKET, WAITING, COMPENSATION, CLOSED, MISSING }

    /** Yönlendirmeden sonra gösterilecek sonuç mesajı. */
    record Notice(FacesMessage.Severity severity, String text) {
    }

    private EventService events;
    private ReservationService reservations;
    private CheckoutService checkout;
    private PaymentOverviewService overviews;
    private CurrentAccount account;
    private HttpServletRequest request;

    private String reservation;
    private boolean loaded;
    private Reservation current;
    private PaymentOverview overview;
    private Event event;

    protected PaymentView() {
        // CDI proxy constructor.
    }

    @Inject
    public PaymentView(EventService events, ReservationService reservations, CheckoutService checkout,
                       PaymentOverviewService overviews, CurrentAccount account, HttpServletRequest request) {
        this.events = events;
        this.reservations = reservations;
        this.checkout = checkout;
        this.overviews = overviews;
        this.account = account;
        this.request = request;
    }

    /** "Ödemeyi tamamla". Aynı formun yeniden gönderimi aynı anahtarı taşır; ikinci tahsilat başlamaz. */
    public String pay() {
        String posted = request.getParameter(RESERVATION_FIELD);
        try {
            UUID owner = formOwner();
            UUID id = MyReservationsView.parseReference(posted);
            long attempt = parseAttempt(request.getParameter("attempt"),
                    overviews.find(owner, id).declinedPayments());
            boolean free = reservations.find(owner, id).getTotalPrice().signum() == 0;
            CheckoutResult result = checkout.checkout(owner, id, paymentKey(id, attempt));
            Notice notice = notice(result.status(), result.ticket().isPresent(), free);
            if (notice != null) {
                message(notice.severity(), notice.text());
            }
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
        }
        return pageFor(posted);
    }

    /** Ödenmemiş rezervasyondan vazgeçer. Bu arada durum değiştiyse hiçbir şey iptal edilmez. */
    public String giveUp() {
        String posted = request.getParameter(RESERVATION_FIELD);
        try {
            UUID owner = formOwner();
            UUID id = MyReservationsView.parseReference(posted);
            Reservation found = reservations.find(owner, id);
            if (screenFor(found.getStatus(), overviews.find(owner, id).payment(), false) != Screen.PAY) {
                message(FacesMessage.SEVERITY_WARN, "Rezervasyonun durumu değişti; iptal edilmedi.");
                return pageFor(posted);
            }
            Reservation cancelled = reservations.cancel(owner, id);
            message(FacesMessage.SEVERITY_INFO, BookingView.cancellationMessage(cancelled.getStatus()));
            return "/bilet?faces-redirect=true&event=" + cancelled.getEventId();
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
            return pageFor(posted);
        }
    }

    static Screen screenFor(ReservationStatus status, PaymentStatus payment, boolean hasTicket) {
        if (payment == PaymentStatus.COMPENSATION_REQUIRED) {
            return Screen.COMPENSATION;
        }
        // Sonucu kesinleşmemiş tahsilat varken, rezervasyon kapanmış olsa bile yeni ödeme önerilmez.
        if (payment == PaymentStatus.PENDING || payment == PaymentStatus.UNKNOWN) {
            return Screen.WAITING;
        }
        if (status == ReservationStatus.ACTIVE) {
            return Screen.PAY;
        }
        return status == ReservationStatus.CONFIRMED && hasTicket ? Screen.TICKET : Screen.CLOSED;
    }

    /**
     * Anahtar sunucuda üretilir: rezervasyon ve kesin reddedilmiş deneme sayısı aynıysa anahtar da aynıdır.
     * Yalnız kesin redden sonra açılan sayfa yeni bir anahtar üretir.
     */
    static String paymentKey(UUID reservationId, long attempt) {
        return "web-" + reservationId + "-" + attempt;
    }

    /** Formdaki deneme sayısı; kayıtlı red sayısını aşan veya bozuk değer kabul edilmez. */
    static long parseAttempt(String value, long declinedPayments) {
        if (value != null && value.matches("\\d{1,9}")) {
            long attempt = Long.parseLong(value);
            if (attempt <= declinedPayments) {
                return attempt;
            }
        }
        throw new DomainException(DomainException.Kind.VALIDATION, "Ödeme formu geçersiz. Sayfayı yenileyin.");
    }

    /** Onaylanmış ama biletsiz sonuç için mesaj yoktur; sayfa güncel durumu gösterir. */
    static Notice notice(PaymentStatus status, boolean hasTicket, boolean free) {
        return switch (status) {
            case APPROVED -> hasTicket ? new Notice(FacesMessage.SEVERITY_INFO,
                    free ? "Biletin onaylandı." : "Ödemen onaylandı.") : null;
            case DECLINED -> new Notice(FacesMessage.SEVERITY_ERROR, "Ödeme reddedildi. Tekrar deneyebilirsin.");
            case PENDING, UNKNOWN -> new Notice(FacesMessage.SEVERITY_WARN, "Ödeme sonucu henüz kesin değil.");
            case COMPENSATION_REQUIRED -> new Notice(FacesMessage.SEVERITY_WARN,
                    "Ödeme alındı ancak rezervasyon onaylanamadı.");
        };
    }

    static String compensationText(RefundStatus refund) {
        if (refund == null) {
            return "Telafi iadesi henüz başlatılamadı.";
        }
        return switch (refund) {
            case COMPLETED -> "Alınan tutar için telafi iadesi tamamlandı.";
            case PENDING, PROVIDER_APPROVED -> "Telafi iadesi henüz tamamlanmadı.";
            case DECLINED, UNKNOWN -> "Telafi iadesi sonuçlanamadı; elle incelenmesi gerekiyor.";
        };
    }

    /** Aynı anahtarla yeniden istek yalnız bu iki durumda telafiyi ilerletebilir. */
    static boolean isCompensationRetryable(RefundStatus refund) {
        return refund == null || refund == RefundStatus.PROVIDER_APPROVED;
    }

    private static String pageFor(String posted) {
        try {
            return PAGE + MyReservationsView.parseReference(posted);
        } catch (DomainException exception) {
            return "/rezervasyonlarim?faces-redirect=true";
        }
    }

    private void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            UUID owner = account.require().id();
            // Gönderimde sayfa parametresi eylemden sonra atanır; numara o sırada formdan okunur.
            UUID id = MyReservationsView.parseReference(
                    reservation != null ? reservation : request.getParameter(RESERVATION_FIELD));
            Reservation found = reservations.find(owner, id);
            overview = overviews.find(owner, id);
            event = events.findIncludingInactive(found.getEventId());
            current = found;
        } catch (DomainException exception) {
            // Başkasına ait kayıt ile olmayan kayıt ekranda ayırt edilmez.
            current = null;
        }
    }

    public Screen getScreen() {
        load();
        return current == null ? Screen.MISSING
                : screenFor(current.getStatus(), overview.payment(), overview.ticket() != null);
    }

    /**
     * Gönderimde form her durumda çizilir: çizilmeyen formun eylemi çalışmaz ve kullanıcı sonucu göremez.
     * İşleme izin verme kararı servislerdedir.
     */
    public boolean isFormVisible() {
        Screen screen = getScreen();
        return screen != Screen.MISSING && ("POST".equals(request.getMethod()) || screen == Screen.PAY
                || screen == Screen.COMPENSATION && isCompensationRetryable(overview.refund()));
    }

    public Reservation getBooking() {
        load();
        return current;
    }

    public Event getEvent() {
        load();
        return event;
    }

    public List<Integer> getSeatNumbers() {
        load();
        return current == null ? List.of() : current.getSeatNumbers().stream().sorted().toList();
    }

    public String getEventDate() {
        load();
        return event == null ? null : formatDay(event.getStartsAt());
    }

    public String getEventTime() {
        load();
        return event == null ? null : formatClock(event.getStartsAt());
    }

    public List<String> getTicketCodeGroups() {
        return getScreen() == Screen.TICKET ? codeGroups(overview.ticket().code()) : List.of();
    }

    static String formatDay(Instant instant) {
        return DAY.format(instant.atZone(CatalogView.ZONE));
    }

    static String formatClock(Instant instant) {
        return CLOCK.format(instant.atZone(CatalogView.ZONE));
    }

    /** Uzun bilet kodu okunabilsin diye dörderli parçalara ayrılır; karakterler değişmez. */
    static List<String> codeGroups(String code) {
        return IntStream.iterate(0, start -> start < code.length(), start -> start + CODE_GROUP)
                .mapToObj(start -> code.substring(start, Math.min(start + CODE_GROUP, code.length())))
                .toList();
    }

    public PaymentOverview getOverview() {
        load();
        return overview;
    }

    public boolean isFree() {
        load();
        return current != null && current.getTotalPrice().signum() == 0;
    }

    public String getHeading() {
        return switch (getScreen()) {
            case PAY -> isFree() ? "Bilet onayı" : "Ödeme";
            case TICKET -> "Biletin hazır";
            case WAITING -> "Ödeme sonucu bekleniyor";
            case COMPENSATION -> "Rezervasyon onaylanamadı";
            case CLOSED -> BookingView.statusText(current.getStatus());
            case MISSING -> "Rezervasyon bulunamadı";
        };
    }

    public String getCompensationText() {
        return getScreen() == Screen.COMPENSATION ? compensationText(overview.refund()) : null;
    }

    public String getDeadline() {
        load();
        return current == null || current.getExpiresAt() == null ? null : current.getExpiresAt().toString();
    }

    public String getDeadlineText() {
        load();
        return current == null || current.getExpiresAt() == null
                ? null : BookingView.formatTime(current.getExpiresAt());
    }

    public String getCsrfToken() {
        return SessionCsrf.token(request.getSession());
    }

    private UUID formOwner() {
        UUID owner = account.require().id();
        if (!SessionCsrf.accepts(request.getSession(false), request.getParameter("csrfToken"))) {
            throw new DomainException(DomainException.Kind.CSRF, "Oturum belirteci geçersiz. Sayfayı yenileyin.");
        }
        return owner;
    }

    private static void message(FacesMessage.Severity severity, String text) {
        FacesContext context = FacesContext.getCurrentInstance();
        context.addMessage(null, new FacesMessage(severity, text, null));
        context.getExternalContext().getFlash().setKeepMessages(true);
    }

    public String getReservation() { return reservation; }
    public void setReservation(String reservation) { this.reservation = reservation; }
}
