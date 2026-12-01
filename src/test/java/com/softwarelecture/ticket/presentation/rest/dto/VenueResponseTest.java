package com.softwarelecture.ticket.presentation.rest.dto;

import com.softwarelecture.ticket.domain.model.Venue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VenueResponseTest {
    @Test
    void copiesVenueFields() {
        VenueResponse response = new VenueResponse(Venue.create(" Salon ", " Ankara ", " Atatürk Bulvarı 1 "));

        assertNull(response.id);
        assertEquals("Salon", response.name);
        assertEquals("Ankara", response.city);
        assertEquals("Atatürk Bulvarı 1", response.address);
    }
}
