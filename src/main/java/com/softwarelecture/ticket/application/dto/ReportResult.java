
package com.softwarelecture.ticket.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ReportResult(
        Instant from,
        Instant to,
        List<EventOccupancy> events,
        ReservationSummary reservations,
        RevenueSummary revenue) {

    public ReportResult {
        events = List.copyOf(events);
    }

    public record EventOccupancy(
            Long eventId,
            String title,
            Instant startsAt,
            boolean active,
            int capacity,
            int occupiedSeats,
            int availableSeats,
            BigDecimal occupancyRate) {
    }

    public record ReservationSummary(
            long total,
            long active,
            long confirmed,
            long cancelled,
            long expired,
            long refundPending,
            long refunded) {
    }

    public record RevenueSummary(
            BigDecimal grossRevenue,
            BigDecimal refundedAmount,
            BigDecimal netRevenue,
            String currency) {
    }
}
