package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.CheckoutResult.TicketInfo;
import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.Refund;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Ticket;
import com.softwarelecture.ticket.domain.repository.PaymentRepository;
import com.softwarelecture.ticket.domain.repository.RefundRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.TicketRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** Rezervasyon sahibine ödeme, bilet ve iade durumunu idempotency anahtarı istemeden okur. */
@ApplicationScoped
@Transactional
public class PaymentOverviewService {
    private ReservationRepository reservations;
    private PaymentRepository payments;
    private TicketRepository tickets;
    private RefundRepository refunds;

    protected PaymentOverviewService() {
        // CDI proxy constructor.
    }

    @Inject
    public PaymentOverviewService(ReservationRepository reservations, PaymentRepository payments,
                                  TicketRepository tickets, RefundRepository refunds) {
        this.reservations = reservations;
        this.payments = payments;
        this.tickets = tickets;
        this.refunds = refunds;
    }

    public PaymentOverview find(UUID userId, UUID reservationId) {
        requireOwner(userId, reservationId);
        List<Payment> attempts = payments.findByReservationId(reservationId);
        long declinedPayments = attempts.stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.DECLINED).count();
        Optional<Payment> payment = current(attempts,
                attempt -> attempt.getStatus() != PaymentStatus.DECLINED, Payment::getCreatedAt);
        if (payment.isEmpty()) {
            return new PaymentOverview(null, null, null, null, declinedPayments, 0);
        }
        UUID paymentId = payment.get().getId();
        List<Refund> refundAttempts = refunds.findByPaymentId(paymentId);
        RefundStatus refund = current(refundAttempts,
                attempt -> attempt.getStatus() != RefundStatus.DECLINED, Refund::getCreatedAt)
                .map(Refund::getStatus).orElse(null);
        long declinedRefunds = refundAttempts.stream()
                .filter(attempt -> attempt.getStatus() == RefundStatus.DECLINED).count();
        TicketInfo ticket = payment.get().getStatus() == PaymentStatus.APPROVED
                ? tickets.findByPaymentId(paymentId).filter(Ticket::isValid)
                        .map(found -> new TicketInfo(found.getId(), found.getCode(), found.getIssuedAt()))
                        .orElse(null)
                : null;
        return new PaymentOverview(paymentId, payment.get().getStatus(), ticket, refund, declinedPayments,
                declinedRefunds);
    }

    private void requireOwner(UUID userId, UUID reservationId) {
        if (userId == null) {
            throw new DomainException(DomainException.Kind.UNAUTHENTICATED, "Oturum gerekli.");
        }
        if (reservationId == null) {
            throw new DomainException(DomainException.Kind.VALIDATION, "Rezervasyon numarası gerekli.");
        }
        if (reservations.findOwned(reservationId, userId, false).isEmpty()) {
            throw reservations.exists(reservationId)
                    ? new DomainException(DomainException.Kind.FORBIDDEN, "Bu işleme erişim izniniz yok.")
                    : new DomainException(DomainException.Kind.NOT_FOUND, "Rezervasyon bulunamadı.");
        }
    }

    /** Süren veya sonuçlanmış girişim; hepsi reddedildiyse en yenisi. */
    private static <T> Optional<T> current(List<T> attempts, Predicate<T> blocking, Function<T, Instant> createdAt) {
        return attempts.stream().filter(blocking).findFirst()
                .or(() -> attempts.stream().max(Comparator.comparing(createdAt)));
    }
}
