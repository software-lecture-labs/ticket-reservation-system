package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminViewTest {
    private static final String TOO_LARGE_PAGE = "2147483647";

    @Test
    void enteredTimeIsReadAsTurkeyTime() {
        assertEquals(Instant.parse("2027-01-06T17:30:00Z"),
                AdminEventFormView.parseStart("2027-01-06T20:30", null));
    }

    @Test
    void storedTimeIsShownInTurkeyTime() {
        assertEquals("2027-01-06T20:30", AdminEventFormView.formatStart(Instant.parse("2027-01-06T17:30:00Z")));
    }

    @Test
    void unchangedTimeKeepsTheStoredInstant() {
        Instant stored = Instant.parse("2027-01-06T17:30:33.255193Z");

        assertEquals(stored, AdminEventFormView.parseStart("2027-01-06T20:30", stored));
    }

    @Test
    void changedTimeReplacesTheStoredInstant() {
        Instant stored = Instant.parse("2027-01-06T17:30:33.255193Z");

        assertEquals(Instant.parse("2027-01-06T18:00:00Z"), AdminEventFormView.parseStart("2027-01-06T21:00", stored));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"yarın", "2027-13-01T10:00"})
    void invalidTimesAreRejected(String value) {
        assertThrows(DomainException.class, () -> AdminEventFormView.parseStart(value, null));
    }

    @ParameterizedTest
    @CsvSource({"' 220,50 ', 220.50", "220.5, 220.5", "0, 0"})
    void pricesAcceptCommaOrDotWithAtMostTwoDecimals(String entered, BigDecimal expected) {
        assertEquals(expected, AdminEventFormView.parsePrice(entered));
    }

    @Test
    void storedPriceIsShownWithAComma() {
        assertEquals("220,50", AdminEventFormView.formatPrice(new BigDecimal("220.50")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"-1", "1.250", "1.250,00", "10,999", "abc"})
    void ambiguousOrNegativePricesAreRejected(String value) {
        assertThrows(DomainException.class, () -> AdminEventFormView.parsePrice(value));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"abc", "0", "-3", TOO_LARGE_PAGE})
    void invalidAdminPageNumbersFallBackToTheFirstPage(String value) {
        AdminEventsView view = new AdminEventsView();
        view.setPage(value);

        assertEquals(1, view.getPageNumber());
    }

    @Test
    void validAdminPageNumberIsUsed() {
        AdminEventsView view = new AdminEventsView();
        view.setPage("2");

        assertEquals(2, view.getPageNumber());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"abc", "0", "-3", TOO_LARGE_PAGE})
    void invalidInactivePageNumbersFallBackToTheFirstPage(String value) {
        AdminEventsView view = new AdminEventsView();
        view.setInactivePage(value);

        assertEquals(1, view.getInactivePageNumber());
    }

    @Test
    void inactiveListIsPagedIndependentlyOfTheActiveList() {
        AdminEventsView view = new AdminEventsView();
        view.setPage("2");
        view.setInactivePage("3");

        assertEquals(3, view.getInactivePageNumber());
        assertEquals(2, view.getPageNumber());
    }
}
