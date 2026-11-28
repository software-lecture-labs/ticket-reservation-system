package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminViewTest {
    @Test
    void enteredTimeIsReadAsTurkeyTime() {
        assertEquals(Instant.parse("2027-01-06T17:30:00Z"),
                AdminEventFormView.parseStart("2027-01-06T20:30", null));
        assertEquals("2027-01-06T20:30",
                AdminEventFormView.formatStart(Instant.parse("2027-01-06T17:30:00Z")));
    }

    @Test
    void unchangedTimeKeepsTheStoredInstant() {
        Instant stored = Instant.parse("2027-01-06T17:30:33.255193Z");
        assertEquals(stored, AdminEventFormView.parseStart("2027-01-06T20:30", stored));
        assertEquals(Instant.parse("2027-01-06T18:00:00Z"),
                AdminEventFormView.parseStart("2027-01-06T21:00", stored));
    }

    @Test
    void invalidTimesAreRejected() {
        for (String value : new String[] {null, "", "yarın", "2027-13-01T10:00"}) {
            assertThrows(DomainException.class, () -> AdminEventFormView.parseStart(value, null));
        }
    }

    @Test
    void pricesAcceptCommaOrDotWithAtMostTwoDecimals() {
        assertEquals(new BigDecimal("220.50"), AdminEventFormView.parsePrice(" 220,50 "));
        assertEquals(new BigDecimal("220.5"), AdminEventFormView.parsePrice("220.5"));
        assertEquals(new BigDecimal("0"), AdminEventFormView.parsePrice("0"));
        assertEquals("220,50", AdminEventFormView.formatPrice(new BigDecimal("220.50")));
    }

    @Test
    void ambiguousOrNegativePricesAreRejected() {
        for (String value : new String[] {null, "", "-1", "1.250", "1.250,00", "10,999", "abc"}) {
            assertThrows(DomainException.class, () -> AdminEventFormView.parsePrice(value));
        }
    }

    @Test
    void invalidAdminPageNumbersFallBackToTheFirstPage() {
        AdminEventsView view = new AdminEventsView();
        for (String value : new String[] {null, "abc", "0", "-3", String.valueOf(Integer.MAX_VALUE)}) {
            view.setPage(value);
            assertEquals(1, view.getPageNumber());
        }
        view.setPage("2");
        assertEquals(2, view.getPageNumber());
    }

    @Test
    void inactiveListIsPagedIndependentlyOfTheActiveList() {
        AdminEventsView view = new AdminEventsView();
        view.setPage("2");
        for (String value : new String[] {null, "abc", "0", "-3", String.valueOf(Integer.MAX_VALUE)}) {
            view.setInactivePage(value);
            assertEquals(1, view.getInactivePageNumber());
        }
        view.setInactivePage("3");
        assertEquals(3, view.getInactivePageNumber());
        assertEquals(2, view.getPageNumber());
    }
}
