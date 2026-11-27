package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.model.Category;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogViewTest {
    @Test
    void dateFilterCoversTheWholeSelectedDayInTurkishTime() {
        assertEquals(Instant.parse("2030-04-30T21:00:00Z"), CatalogView.startOf("2030-05-01"));
        assertEquals(Instant.parse("2030-05-01T21:00:00Z"), CatalogView.endOf("2030-05-01"));
    }

    @Test
    void endDateBeforeStartDateIsRejected() {
        assertTrue(CatalogView.isReversed(CatalogView.startOf("2030-05-02"), CatalogView.endOf("2030-05-01")));
        assertFalse(CatalogView.isReversed(CatalogView.startOf("2030-05-01"), CatalogView.endOf("2030-05-01")));
    }

    @Test
    void blankDatesDoNotFilter() {
        assertNull(CatalogView.startOf(""));
        assertNull(CatalogView.endOf(null));
    }

    @Test
    void invalidPageFallsBackToFirstPage() {
        CatalogView view = new CatalogView();
        view.setPage("abc");
        assertEquals(1, view.getPageNumber());
        view.setPage("-3");
        assertEquals(1, view.getPageNumber());
    }

    @Test
    void categoryIsFoundOnlyByAnExistingId() {
        Category concert = category(1L);
        List<Category> categories = List.of(concert, category(2L));
        assertSame(concert, CatalogView.findCategory(categories, "1"));
        assertNull(CatalogView.findCategory(categories, "999"));
        assertNull(CatalogView.findCategory(categories, "abc"));
        assertNull(CatalogView.findCategory(categories, null));
    }

    @Test
    void unknownCategoryDoesNotFallBackToAllEvents() {
        assertTrue(CatalogView.isUnknownCategory("0", null));
        assertTrue(CatalogView.isUnknownCategory("abc", null));
        assertFalse(CatalogView.isUnknownCategory("", null));
        assertFalse(CatalogView.isUnknownCategory(null, null));
        assertFalse(CatalogView.isUnknownCategory("1", category(1L)));
    }

    @Test
    void zeroPriceIsShownAsFree() {
        CatalogView view = new CatalogView();
        assertEquals("Ücretsiz", view.formatPrice(BigDecimal.ZERO));
        assertEquals("1.250,50 TL", view.formatPrice(new BigDecimal("1250.5")));
    }

    private static Category category(Long id) {
        return new Category() {
            @Override
            public Long getId() { return id; }
        };
    }
}
