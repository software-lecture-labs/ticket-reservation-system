package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.VenueService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.Venue;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.time.Instant;

/** Tek etkinliğin detay sayfası. */
@Named
@RequestScoped
public class EventDetailView {
    private EventService events;
    private VenueService venues;

    private String id;
    private Event event;
    private boolean loaded;

    protected EventDetailView() {
        // CDI proxy constructor.
    }

    @Inject
    public EventDetailView(EventService events, VenueService venues) {
        this.events = events;
        this.venues = venues;
    }

    /** Bulunamayan, pasif veya hatalı kimlikli etkinlik için null. */
    public Event getEvent() {
        if (!loaded) {
            loaded = true;
            Long number = parseId(id);
            if (number != null) {
                try {
                    event = events.find(number);
                } catch (DomainException exception) {
                    event = null;
                }
            }
        }
        return event;
    }

    public Venue getVenue() {
        Event current = getEvent();
        return current == null ? null : venues.listAll().stream()
                .filter(venue -> venue.getId().equals(current.getVenueId()))
                .findFirst()
                .orElse(null);
    }

    /** Satışa açıklık kararı etkinliğin kendi kuralından alınır. */
    public boolean isOnSale() {
        Event current = getEvent();
        if (current == null || current.getAvailableSeats() < 1) {
            return false;
        }
        try {
            current.requireReservationAllowed(Instant.now());
            return true;
        } catch (DomainException exception) {
            return false;
        }
    }

    static Long parseId(String value) {
        if (value == null) {
            return null;
        }
        try {
            long number = Long.parseLong(value);
            return number > 0 ? number : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
}
