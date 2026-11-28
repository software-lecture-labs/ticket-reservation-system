package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.CreateReservation;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.math.BigDecimal;

@Named
@RequestScoped
public class BookingView {
    /** Bundan büyük salonlarda harita çizilmez; koltukları servis kendisi atar. */
    static final int SEAT_MAP_LIMIT = 500;
    static final int SEAT_GROUP_SIZE = 100;
    static final int SEAT_SELECTION_LIMIT = 10;

    @Inject
    private EventService events;
    @Inject
    private ReservationService reservations;
    @Inject
    private CurrentAccount account;
    @Inject
    private HttpServletRequest request;

    private Long eventId;
    @Min(1)
    @Max(10)
    private int quantity = 1;
    @NotBlank
    @Size(max = 100)
    private String customerName;
    @NotBlank
    @Email
    @Size(max = 254)
    private String customerEmail;
    private String reservationId;
    private Reservation result;
    private Event event;
    private boolean eventLoaded;
    private List<EventSeat> seats;

    public void book() {
        List<Integer> chosen = parseSeats(request.getParameterValues("seat"));
        try {
            UUID owner = formOwner();
            if (isSeatMap()) {
                String problem = selectionProblem(chosen);
                if (problem != null) {
                    message(FacesMessage.SEVERITY_ERROR, problem);
                    return;
                }
                quantity = chosen.size();
            } else {
                chosen = List.of();
            }
            result = reservations.create(owner,
                    new CreateReservation(getEventId(), customerName, customerEmail, quantity, chosen));
            // Rezervasyon kontenjanı değiştirir; etkinlik ve koltuklar sonraki okumada tazelenir.
            forgetInventory();
            reservationId = result.getId().toString();
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
            // Koltuk listesi gönderimden önce okunmuş olabilir; güncel durum yeniden istenir.
            forgetInventory();
            warnAboutTakenSeats(chosen);
        }
    }

    private void forgetInventory() {
        event = null;
        eventLoaded = false;
        seats = null;
    }

    private void warnAboutTakenSeats(List<Integer> chosen) {
        if (chosen.isEmpty()) {
            return;
        }
        List<Integer> taken = loadSeats().stream()
                .filter(seat -> !seat.isAvailable() && chosen.contains(seat.getNumber()))
                .map(EventSeat::getNumber)
                .toList();
        if (!taken.isEmpty()) {
            message(FacesMessage.SEVERITY_WARN, "Dolu olan koltuklar seçiminden çıkarıldı: " + seatText(taken));
        }
    }

    /** Boş seçim servise gönderilmez: servis boş listede koltukları kendisi atar. */
    static String selectionProblem(List<Integer> chosen) {
        if (chosen.isEmpty()) {
            return "En az bir koltuk seç.";
        }
        return chosen.size() > SEAT_SELECTION_LIMIT
                ? "Tek rezervasyonda en fazla " + SEAT_SELECTION_LIMIT + " koltuk seçebilirsin." : null;
    }

    /** Formdaki işaretli kutular; sayı olmayan ve yinelenen değerler atılır. */
    static List<Integer> parseSeats(String[] values) {
        if (values == null) {
            return List.of();
        }
        return Arrays.stream(values)
                .filter(value -> value != null && value.matches("[1-9][0-9]{0,8}"))
                .map(Integer::valueOf)
                .distinct()
                .sorted()
                .toList();
    }

    static List<SeatGroup> groupSeats(List<EventSeat> all, List<Integer> chosen) {
        List<SeatGroup> groups = new ArrayList<>();
        for (int start = 0; start < all.size(); start += SEAT_GROUP_SIZE) {
            List<SeatChoice> choices = all.subList(start, Math.min(start + SEAT_GROUP_SIZE, all.size())).stream()
                    .map(seat -> new SeatChoice(seat.getNumber(), seat.isAvailable(),
                            seat.isAvailable() && chosen.contains(seat.getNumber())))
                    .toList();
            groups.add(new SeatGroup(choices.get(0).getNumber() + "–" + choices.get(choices.size() - 1).getNumber(),
                    choices));
        }
        return groups;
    }

    private List<EventSeat> loadSeats() {
        if (seats == null) {
            seats = List.of();
            if (isSeatMap()) {
                try {
                    seats = reservations.listSeats(getEventId());
                } catch (DomainException exception) {
                    message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
                }
            }
        }
        return seats;
    }

    public Event getEvent() {
        if (!eventLoaded) {
            eventLoaded = true;
            Long id = getEventId();
            if (id != null) {
                try {
                    event = events.find(id);
                } catch (DomainException exception) {
                    event = null;
                }
            }
        }
        return event;
    }

    /**
     * Gönderimde form her durumda çizilir: çizilmeyen formun eylemi çalışmaz ve kullanıcı hata göremez.
     * Satışa açıklığın asıl denetimi servistedir.
     */
    public boolean isFormVisible() {
        return result == null && getEvent() != null && ("POST".equals(request.getMethod()) || isOnSale());
    }

    private boolean isOnSale() {
        Event current = getEvent();
        if (current.getAvailableSeats() < 1) {
            return false;
        }
        try {
            current.requireReservationAllowed(Instant.now());
            return true;
        } catch (DomainException exception) {
            return false;
        }
    }

    public boolean isSeatMap() {
        return getEvent() != null && getEvent().getCapacity() <= SEAT_MAP_LIMIT;
    }

    public List<SeatGroup> getSeatGroups() {
        return groupSeats(loadSeats(), parseSeats(request.getParameterValues("seat")));
    }

    public List<Integer> getSelectedSeats() {
        return getSeatGroups().stream()
                .flatMap(group -> group.getSeats().stream())
                .filter(SeatChoice::isSelected)
                .map(SeatChoice::getNumber)
                .toList();
    }

    public BigDecimal getSelectedTotal() {
        return getEvent().getTicketPrice().multiply(BigDecimal.valueOf(getSelectedSeats().size()));
    }

    public void cancel() {
        try {
            result = reservations.cancel(formOwner(), UUID.fromString(reservationId));
            message(FacesMessage.SEVERITY_INFO, cancellationMessage(result.getStatus()));
        } catch (IllegalArgumentException exception) {
            message(FacesMessage.SEVERITY_ERROR, "Geçerli bir rezervasyon numarası girin.");
        } catch (DomainException exception) {
            message(FacesMessage.SEVERITY_ERROR, exception.getMessage());
        }
    }

    static String cancellationMessage(ReservationStatus status) {
        return switch (status) {
            case REFUND_PENDING -> "İade talebi alındı; ödeme iadesi onaylandığında koltuklar serbest kalacak.";
            case EXPIRED -> "Rezervasyonun süresi doldu; koltuklar serbest bırakıldı.";
            default -> "Rezervasyon iptal edildi; kontenjan iade edildi.";
        };
    }

    static String statusText(ReservationStatus status) {
        return switch (status) {
            case ACTIVE -> "Ödeme bekliyor";
            case CONFIRMED -> "Onaylandı";
            case CANCELLED -> "İptal edildi";
            case EXPIRED -> "Süresi doldu";
            case REFUND_PENDING -> "İade bekleniyor";
            case REFUNDED -> "İade edildi";
        };
    }

    /** Ücretsiz rezervasyon da onaylanana kadar ACTIVE kalır; yalnız ekrandaki ifade "ödeme" demez. */
    static String statusText(ReservationStatus status, BigDecimal totalPrice) {
        return status == ReservationStatus.ACTIVE && totalPrice.signum() == 0
                ? "Onay bekliyor" : statusText(status);
    }

    /** Kayıtlar UTC tutulur; ekranda Türkiye saati ve Türkçe tarih gösterilir. */
    static String formatTime(Instant instant) {
        return CatalogView.DATE_FORMAT.format(instant.atZone(CatalogView.ZONE));
    }

    static String seatText(List<Integer> seats) {
        return seats.stream().sorted().map(String::valueOf).collect(Collectors.joining(", "));
    }

    public String getCsrfToken() {
        return SessionCsrf.token(request.getSession());
    }

    private UUID formOwner() {
        UUID owner = account.require().id();
        if (!SessionCsrf.accepts(request.getSession(false), request.getParameter("csrfToken"))) {
            throw new DomainException(DomainException.Kind.CSRF, "Oturum belirteci geçersiz.");
        }
        return owner;
    }

    private static void message(FacesMessage.Severity severity, String text) {
        FacesContext.getCurrentInstance().addMessage(null, new FacesMessage(severity, text, null));
    }

    /** Alan doğrulaması başarısız olursa model güncellenmez; etkinlik gönderilen gizli alandan okunur. */
    public Long getEventId() {
        return eventId != null ? eventId : EventDetailView.parseId(request.getParameter("booking:event"));
    }
    public void setEventId(Long eventId) { this.eventId = eventId; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public String getReservationId() { return reservationId; }
    public void setReservationId(String reservationId) { this.reservationId = reservationId; }
    public String getResultId() { return result == null ? null : result.getId().toString(); }
    public String getResultStatus() {
        return result == null ? null : statusText(result.getStatus(), result.getTotalPrice());
    }
    public List<Integer> getResultSeatNumbers() {
        return result == null ? List.of() : result.getSeatNumbers().stream().sorted().toList();
    }
    public boolean isResultFree() { return result != null && result.getTotalPrice().signum() == 0; }
    public BigDecimal getResultTotalPrice() { return result == null ? null : result.getTotalPrice(); }
    public String getResultSeats() { return result == null ? null : seatText(result.getSeatNumbers()); }
    public String getResultExpiresAt() { return result == null || result.getExpiresAt() == null ? null : formatTime(result.getExpiresAt()); }
    public String getResultDeadline() {
        return result == null || result.getExpiresAt() == null ? null : result.getExpiresAt().toString();
    }

    public static final class SeatGroup {
        private final String label;
        private final List<SeatChoice> seats;

        SeatGroup(String label, List<SeatChoice> seats) {
            this.label = label;
            this.seats = List.copyOf(seats);
        }

        public String getLabel() { return label; }
        public List<SeatChoice> getSeats() { return seats; }
    }

    public static final class SeatChoice {
        private final int number;
        private final boolean available;
        private final boolean selected;

        SeatChoice(int number, boolean available, boolean selected) {
            this.number = number;
            this.available = available;
            this.selected = selected;
        }

        public int getNumber() { return number; }
        public boolean isAvailable() { return available; }
        public boolean isSelected() { return selected; }
    }
}
