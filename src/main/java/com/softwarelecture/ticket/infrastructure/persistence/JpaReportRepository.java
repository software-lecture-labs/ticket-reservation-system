
package com.softwarelecture.ticket.infrastructure.persistence;

import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.repository.ReportRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@ApplicationScoped
public class JpaReportRepository implements ReportRepository {

    @PersistenceContext(unitName = "ticketPU")
    private EntityManager entityManager;

    @Override
    public List<Event> findEvents(Instant from, Instant to) {
        return entityManager.createQuery("""
                SELECT e FROM Event e
                WHERE e.startsAt >= :from AND e.startsAt < :to
                ORDER BY e.startsAt, e.id
                """, Event.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
    }

    @Override
    public long countReservations(Instant from, Instant to) {
        return entityManager.createQuery("""
                SELECT COUNT(r) FROM Reservation r
                WHERE r.createdAt >= :from AND r.createdAt < :to
                """, Long.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .getSingleResult();
    }

    @Override
    public long countReservationsByStatus(
            Instant from, Instant to, ReservationStatus status) {
        return entityManager.createQuery("""
                SELECT COUNT(r) FROM Reservation r
                WHERE r.createdAt >= :from AND r.createdAt < :to
                AND r.status = :status
                """, Long.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("status", status)
                .getSingleResult();
    }

    @Override
    public BigDecimal sumCollectedPayments(Instant from, Instant to) {
        BigDecimal total = entityManager.createQuery("""
                SELECT SUM(p.amount) FROM Payment p
                WHERE p.updatedAt >= :from AND p.updatedAt < :to
                AND p.status IN (:approved, :compensation)
                """, BigDecimal.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("approved", PaymentStatus.APPROVED)
                .setParameter("compensation", PaymentStatus.COMPENSATION_REQUIRED)
                .getSingleResult();

        return total == null ? BigDecimal.ZERO : total;
    }

    @Override
    public BigDecimal sumCompletedRefunds(Instant from, Instant to) {
        BigDecimal total = entityManager.createQuery("""
                SELECT SUM(r.amount) FROM Refund r
                WHERE r.updatedAt >= :from AND r.updatedAt < :to
                AND r.status = :status
                """, BigDecimal.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("status", RefundStatus.COMPLETED)
                .getSingleResult();

        return total == null ? BigDecimal.ZERO : total;
    }
}
