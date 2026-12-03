package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.model.Category;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogViewTest {
    private static final Category CONCERT = category(1L);
    private static final List<Category> CATEGORIES = List.of(CONCERT, category(2L));

    @Test
    void dateFilterStartsAtTurkishMidnight() {
        assertEquals(Instant.parse("2030-04-30T21:00:00Z"), CatalogView.startOf("2030-05-01"));
    }

    @Test
    void dateFilterEndsAtTheNextTurkishMidnight() {
        assertEquals(Instant.parse("2030-05-01T21:00:00Z"), CatalogView.endOf("2030-05-01"));
    }

    @Test
    void endDateBeforeStartDateIsReversed() {
        assertTrue(CatalogView.isReversed(CatalogView.startOf("2030-05-02"), CatalogView.endOf("2030-05-01")));
    }

    @Test
    void sameStartAndEndDayIsNotReversed() {
        assertFalse(CatalogView.isReversed(CatalogView.startOf("2030-05-01"), CatalogView.endOf("2030-05-01")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void blankStartDateDoesNotFilter(String value) {
        assertNull(CatalogView.startOf(value));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void blankEndDateDoesNotFilter(String value) {
        assertNull(CatalogView.endOf(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-3"})
    void invalidPageFallsBackToFirstPage(String value) {
        CatalogView view = new CatalogView();
        view.setPage(value);

        assertEquals(1, view.getPageNumber());
    }

    @Test
    void categoryIsFoundByAnExistingId() {
        assertSame(CONCERT, CatalogView.findCategory(CATEGORIES, "1"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"999", "abc"})
    void categoryIsNotFoundWithoutAnExistingId(String id) {
        assertNull(CatalogView.findCategory(CATEGORIES, id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "abc"})
    void unknownCategoryDoesNotFallBackToAllEvents(String id) {
        assertTrue(CatalogView.isUnknownCategory(id, null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void missingCategoryParameterListsAllEvents(String id) {
        assertFalse(CatalogView.isUnknownCategory(id, null));
    }

    @Test
    void foundCategoryIsNotUnknown() {
        assertFalse(CatalogView.isUnknownCategory("1", CONCERT));
    }

    @Test
    void zeroPriceIsShownAsFree() {
        assertEquals("Ücretsiz", new CatalogView().formatPrice(BigDecimal.ZERO));
    }

    @Test
    void priceIsShownInTurkishFormat() {
        assertEquals("1.250,50 TL", new CatalogView().formatPrice(new BigDecimal("1250.5")));
    }

    private static Category category(Long id) {
        return new Category() {
            @Override
            public Long getId() { return id; }
        };
    }
}
