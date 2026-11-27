package com.softwarelecture.ticket.presentation.web;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BookingViewTest {
    @Test
    void timesAreShownInTurkeyTimeAndInTurkish() {
        assertEquals("27 Kasım 2026 Cuma, 23:31",
                BookingView.formatTime(Instant.parse("2026-11-27T20:31:33.614931316Z")));
    }

    @Test
    void turkeyTimeCanFallOnTheNextDay() {
        assertEquals("28 Kasım 2026 Cumartesi, 01:30",
                BookingView.formatTime(Instant.parse("2026-11-27T22:30:00Z")));
    }

    @Test
    void seatNumbersAreListedWithoutBrackets() {
        assertEquals("1", BookingView.seatText(List.of(1)));
        assertEquals("3, 4, 12", BookingView.seatText(List.of(12, 3, 4)));
    }
}
