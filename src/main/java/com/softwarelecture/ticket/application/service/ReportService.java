
package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.ReportResult;
import com.softwarelecture.ticket.application.dto.ReportResult.EventOccupancy;
import com.softwarelecture.ticket.application.dto.ReportResult.ReservationSummary;
import com.softwarelecture.ticket.application.dto.ReportResult.RevenueSummary;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.repository.ReportRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

@ApplicationScoped
@Transactional
public class ReportService {

    private ReportRepository reports;

    protected ReportService() {
        // CDI proxy constructor.
    }

    @Inject
    public ReportService(ReportRepository reports) {
        this.reports = reports;
    }

    public ReportResult generate(Instant from, Instant to) {
        validateDateRange(from, to);

        List<EventOccupancy> events = reports.findEvents(from, to)
                .stream()
                .map(ReportService::calculateOccupancy)
                .toList();

        ReservationSummary reservations = new ReservationSummary(
                reports.countReservations(from, to),
                count(from, to, ReservationStatus.ACTIVE),
                count(from, to, ReservationStatus.CONFIRMED),
                count(from, to, ReservationStatus.CANCELLED),
                count(from, to, ReservationStatus.EXPIRED),
                count(from, to, ReservationStatus.REFUND_PENDING),
                count(from, to, ReservationStatus.REFUNDED));

        BigDecimal grossRevenue = reports.sumCollectedPayments(from, to)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal refundedAmount = reports.sumCompletedRefunds(from, to)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal netRevenue = grossRevenue.subtract(refundedAmount);

        RevenueSummary revenue = new RevenueSummary(
                grossRevenue,
                refundedAmount,
                netRevenue,
                "TRY");

        return new ReportResult(
                from, to, events, reservations, revenue);
    }

    private long count(Instant from, Instant to, ReservationStatus status) {
        return reports.countReservationsByStatus(from, to, status);
    }

    private static EventOccupancy calculateOccupancy(Event event) {
        int capacity = event.getCapacity();
        int availableSeats = event.getAvailableSeats();
        int occupiedSeats = capacity - availableSeats;

        BigDecimal occupancyRate = BigDecimal.valueOf(occupiedSeats)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(capacity), 2, RoundingMode.HALF_UP);

        return new EventOccupancy(
                event.getId(),
                event.getTitle(),
                event.getStartsAt(),
                event.isActive(),
                capacity,
                occupiedSeats,
                availableSeats,
                occupancyRate);
    }

    private static void validateDateRange(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new DomainException(
                    DomainException.Kind.VALIDATION,
                    "Geçerli bir tarih aralığı belirtilmelidir.");
        }
    }
}
