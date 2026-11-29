package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.EventPage;
import com.softwarelecture.ticket.application.dto.EventSearch;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Category;
import com.softwarelecture.ticket.domain.model.Event;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/** Katalog sayfası: filtreleri alır, aramayı uygulama servisine bırakır, sonucu ekrana hazırlar. */
@Named
@RequestScoped
public class CatalogView {
    static final int PAGE_SIZE = 12;
    static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");
    static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM yyyy EEEE, HH:mm", TURKISH);

    private EventService events;
    private NavigationView navigation;

    private String city;
    private String categoryId;
    private String query;
    private String from;
    private String to;
    private String page;

    private EventPage result;
    private String errorMessage;

    protected CatalogView() {
        // CDI proxy constructor.
    }

    @Inject
    public CatalogView(EventService events, NavigationView navigation) {
        this.events = events;
        this.navigation = navigation;
    }

    /** Sayfa sonucu birçok kez okuduğu için arama istek başına yalnız bir kez çalışır. */
    private EventPage loadResult() {
        if (result == null) {
            try {
                Instant start = startOf(from);
                Instant end = endOf(to);
                Category selected = getSelectedCategory();
                if (isReversed(start, end)) {
                    fail("Bitiş tarihi başlangıç tarihinden önce olamaz.");
                } else if (isUnknownCategory(categoryId, selected)) {
                    fail("Kategori bulunamadı.");
                } else {
                    result = events.search(new EventSearch(start, end, city,
                            selected == null ? null : selected.getId(), query,
                            getPageNumber() - 1, PAGE_SIZE));
                }
            } catch (DateTimeParseException exception) {
                fail("Tarih geçersiz. Lütfen takvimden bir tarih seçin.");
            } catch (DomainException exception) {
                fail(exception.getMessage());
            }
        }
        return result;
    }

    private void fail(String message) {
        errorMessage = message;
        result = new EventPage(List.of(), 0, PAGE_SIZE, 0);
    }

    static Instant startOf(String date) {
        return date == null || date.isBlank() ? null : LocalDate.parse(date).atStartOfDay(ZONE).toInstant();
    }

    /** Arama üst sınırı hariç tuttuğu için seçilen günün tamamı ertesi günün başlangıcıyla kapsanır. */
    static Instant endOf(String date) {
        return date == null || date.isBlank()
                ? null : LocalDate.parse(date).plusDays(1).atStartOfDay(ZONE).toInstant();
    }

    /** Bitiş sınırı ertesi güne kaydığı için bir gün ters aralık servise eşit sınır olarak ulaşırdı. */
    static boolean isReversed(Instant start, Instant end) {
        return start != null && end != null && !start.isBefore(end);
    }

    /** Adresten gelen değer listedeki bir kategoriyle eşleşmiyorsa null döner. */
    static Category findCategory(List<Category> categories, String id) {
        return categories.stream()
                .filter(category -> String.valueOf(category.getId()).equals(id))
                .findFirst()
                .orElse(null);
    }

    /** Kategori istenmiş ama bulunamamışsa tüm etkinlikler listelenmemelidir. */
    static boolean isUnknownCategory(String requestedId, Category selected) {
        return requestedId != null && !requestedId.isBlank() && selected == null;
    }

    public Category getSelectedCategory() {
        return findCategory(navigation.getCategories(), categoryId);
    }

    /** Etkinlik yalnız kategori kimliğini taşıdığı için kart etiketi ortak listeden bulunur. */
    public String categoryName(Long id) {
        Category category = findCategory(navigation.getCategories(), String.valueOf(id));
        return category == null ? null : category.getName();
    }

    public List<Event> getEvents() { return loadResult().items(); }

    public String getErrorMessage() {
        loadResult();
        return errorMessage;
    }

    /** Ekranda sayfalar 1'den başlar; bozuk veya eksik değer ilk sayfa sayılır. */
    public int getPageNumber() {
        try {
            return page == null ? 1 : Math.max(1, Integer.parseInt(page));
        } catch (NumberFormatException exception) {
            return 1;
        }
    }

    public long getTotalPages() {
        return (loadResult().totalElements() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    public String formatDate(Instant instant) {
        return DATE_FORMAT.format(instant.atZone(ZONE));
    }

    public String formatPrice(BigDecimal price) {
        if (price.signum() == 0) {
            return "Ücretsiz";
        }
        NumberFormat format = NumberFormat.getNumberInstance(TURKISH);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return format.format(price) + " TL";
    }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getCategoryId() { return categoryId; }
    public void setCategoryId(String categoryId) { this.categoryId = categoryId; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }
    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }
    public String getPage() { return page; }
    public void setPage(String page) { this.page = page; }
}
