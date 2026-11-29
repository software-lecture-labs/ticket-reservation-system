
package com.softwarelecture.ticket.domain.repository;

import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface ReportRepository {

    List<Event> findEvents(Instant from, Instant to);

    long countReservations(Instant from, Instant to);

    long countReservationsByStatus(
            Instant from, Instant to, ReservationStatus status);

    BigDecimal sumCollectedPayments(Instant from, Instant to);

    BigDecimal sumCompletedRefunds(Instant from, Instant to);
}
