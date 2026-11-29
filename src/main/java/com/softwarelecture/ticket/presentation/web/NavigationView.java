package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.service.CategoryService;
import com.softwarelecture.ticket.application.service.VenueService;
import com.softwarelecture.ticket.domain.model.Category;
import com.softwarelecture.ticket.domain.model.Venue;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.text.Collator;
import java.util.List;
import java.util.Locale;

/** Her sayfada görünen ortak öğeler: marka adı, kategori sırası ve şehir listesi. */
@Named
@RequestScoped
public class NavigationView {
    /** Marka adının tek kaynağı; sayfalar bu değeri okur. */
    static final String BRAND_NAME = "Bilet Rezervasyon";
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private CategoryService categoryService;
    private VenueService venueService;

    private List<Category> categories;
    private List<String> cities;

    protected NavigationView() {
        // CDI proxy constructor.
    }

    @Inject
    public NavigationView(CategoryService categoryService, VenueService venueService) {
        this.categoryService = categoryService;
        this.venueService = venueService;
    }

    public String getBrandName() { return BRAND_NAME; }

    /** Liste istek içinde bir kez okunur; sayfa birçok yerde kullanır. */
    public List<Category> getCategories() {
        if (categories == null) {
            categories = categoryService.listAll();
        }
        return List.copyOf(categories);
    }

    public List<String> getCities() {
        if (cities == null) {
            cities = sortTurkish(venueService.listAll().stream().map(Venue::getCity).distinct().toList());
        }
        return List.copyOf(cities);
    }

    /** Varsayılan sıralama "İ" ile başlayan adları "Z"den sonraya koyar; Türkçe sıralama kuralı gerekir. */
    static List<String> sortTurkish(List<String> values) {
        Collator collator = Collator.getInstance(TURKISH);
        return values.stream().sorted(collator::compare).toList();
    }
}
