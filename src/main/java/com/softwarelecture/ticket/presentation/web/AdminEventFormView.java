package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.SaveEvent;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.VenueService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.Venue;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;

/** Etkinlik ekleme ve güncelleme formu. İş kuralları etkinlik servisi ve modelindedir. */
@Named
@RequestScoped
public class AdminEventFormView {
    /** Tarayıcının tarih-saat alanının biçimi. */
    private static final DateTimeFormatter INPUT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final Pattern PRICE_FORMAT = Pattern.compile("\\d{1,10}([.,]\\d{1,2})?");

    private EventService events;
    private VenueService venues;
    private AdminAccess access;
    private HttpServletRequest request;

    private String id;
    private boolean missing;
    @NotBlank
    @Size(max = 150)
    private String title;
    private Long categoryId;
    private Long venueId;
    private String startsAt;
    @Min(1)
    @Max(Event.MAX_CAPACITY)
    private Integer capacity;
    private String price;

    protected AdminEventFormView() {
        // CDI proxy constructor.
    }

    @Inject
    public AdminEventFormView(EventService events, VenueService venues, AdminAccess access,
                              HttpServletRequest request) {
        this.events = events;
        this.venues = venues;
        this.access = access;
        this.request = request;
    }

    /** Sayfa açılırken çalışır: önce erişim denetlenir, düzenlemede mevcut değerler forma konur. */
    public String open() {
        String denied = access.openPage();
        if (denied != null || FacesContext.getCurrentInstance().getResponseComplete() || !isEditing()) {
            return denied;
        }
        Event event = current();
        if (event == null) {
            missing = true;
            return null;
        }
        title = event.getTitle();
        categoryId = event.getCategoryId();
        venueId = event.getVenueId();
        startsAt = formatStart(event.getStartsAt());
        capacity = event.getCapacity();
        price = formatPrice(event.getTicketPrice());
        return null;
    }

    public String save() {
        try {
            access.requireWrite();
            Event saved;
            if (isEditing()) {
                Event existing = current();
                if (existing == null) {
                    throw new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
                }
                saved = events.update(existing.getId(), command(existing.getStartsAt()));
            } else {
                saved = events.create(command(null));
            }
            FacesContext context = FacesContext.getCurrentInstance();
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_INFO,
                    (isEditing() ? "Etkinlik güncellendi: " : "Etkinlik eklendi: ") + saved.getTitle(), null));
            context.getExternalContext().getFlash().setKeepMessages(true);
            return "/yonetim?faces-redirect=true";
        } catch (DomainException exception) {
            FacesContext.getCurrentInstance().addMessage(null,
                    new FacesMessage(FacesMessage.SEVERITY_ERROR, exception.getMessage(), null));
            return null;
        }
    }

    private SaveEvent command(Instant previousStart) {
        return new SaveEvent(title, venueId, categoryId, parseStart(startsAt, previousStart),
                capacity == null ? 0 : capacity, parsePrice(price));
    }

    private Event current() {
        Long number = EventDetailView.parseId(getId());
        if (number == null) {
            return null;
        }
        try {
            return events.find(number);
        } catch (DomainException exception) {
            return null;
        }
    }

    /**
     * Girilen saat Türkiye saatidir. Alan saniye taşımadığı için tarih değiştirilmediyse
     * kayıtlı an aynen korunur.
     */
    static Instant parseStart(String value, Instant previousStart) {
        if (previousStart != null && formatStart(previousStart).equals(value)) {
            return previousStart;
        }
        try {
            return LocalDateTime.parse(value == null ? "" : value, INPUT_FORMAT)
                    .atZone(CatalogView.ZONE).toInstant();
        } catch (DateTimeParseException exception) {
            throw new DomainException(DomainException.Kind.VALIDATION, "Geçerli bir tarih ve saat seç.");
        }
    }

    static String formatStart(Instant instant) {
        return INPUT_FORMAT.format(instant.atZone(CatalogView.ZONE));
    }

    /** Binlik ayırıcı kabul edilmez: "1.250" gibi bir değerin anlamı belirsiz kalır. */
    static BigDecimal parsePrice(String value) {
        String text = value == null ? "" : value.trim();
        if (!PRICE_FORMAT.matcher(text).matches()) {
            throw new DomainException(DomainException.Kind.VALIDATION,
                    "Fiyatı binlik ayırıcı olmadan yaz: 220 veya 220,50.");
        }
        return new BigDecimal(text.replace(',', '.'));
    }

    static String formatPrice(BigDecimal value) {
        return value.toPlainString().replace('.', ',');
    }

    /** Alan doğrulaması başarısız olursa model güncellenmez; numara gönderilen gizli alandan okunur. */
    public String getId() {
        return id != null ? id : request.getParameter("eventId");
    }

    public void setId(String id) { this.id = id; }
    public boolean isEditing() { return getId() != null && !getId().isBlank(); }
    public boolean isMissing() { return missing; }
    public List<Venue> getVenues() { return venues.listAll(); }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public Long getVenueId() { return venueId; }
    public void setVenueId(Long venueId) { this.venueId = venueId; }
    public String getStartsAt() { return startsAt; }
    public void setStartsAt(String startsAt) { this.startsAt = startsAt; }
    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
    public String getPrice() { return price; }
    public void setPrice(String price) { this.price = price; }
}
