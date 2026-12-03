package com.softwarelecture.ticket.presentation.rest.dto;

import com.softwarelecture.ticket.domain.model.Event;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventResponseTest {
    @Test
    void copiesEventFieldsAndFormatsStartTime() {
        Instant startsAt = Instant.parse("2030-05-01T18:30:00Z");
        Event event = Event.create("Konser", "Salon", startsAt, 120, new BigDecimal("250.00"));

        EventResponse response = new EventResponse(event);

        assertNull(response.id);
        assertNull(response.venueId);
        assertNull(response.categoryId);
        assertEquals("Konser", response.title);
        assertEquals("Salon", response.venue);
        assertEquals("2030-05-01T18:30:00Z", response.startsAt);
        assertEquals(120, response.capacity);
        assertEquals(event.getAvailableSeats(), response.availableSeats);
        assertEquals(new BigDecimal("250.00"), response.ticketPrice);
        assertTrue(response.active);
    }
}
