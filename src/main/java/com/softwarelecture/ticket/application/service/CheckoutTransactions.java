package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.CheckoutResult;
import com.softwarelecture.ticket.application.dto.CheckoutResult.TicketInfo;
import com.softwarelecture.ticket.application.port.ReservationCheckout;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.model.Ticket;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Result;
import com.softwarelecture.ticket.domain.repository.PaymentRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.TicketRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
@Transactional(value = Transactional.TxType.REQUIRES_NEW, rollbackOn = Exception.class)
public class CheckoutTransactions {
    private ReservationRepository reservations;
    private PaymentRepository payments;
    private TicketRepository tickets;
    private Clock clock;
    private ReservationCheckout reservationCheckout;

    protected CheckoutTransactions() {
        // CDI proxy constructor.
    }

    @Inject
    public CheckoutTransactions(ReservationRepository reservations, PaymentRepository payments,
                                TicketRepository tickets, Clock clock, ReservationCheckout reservationCheckout) {
        this.reservations = reservations;
        this.payments = payments;
        this.tickets = tickets;
        this.clock = clock;
        this.reservationCheckout = reservationCheckout;
    }

    /**
     * Through the CDI proxy, a new attempt is committed before control returns.
     * Write conflicts propagate so the failed transaction can roll back.
     */
    public CheckoutResult begin(UUID userId, UUID reservationId, String idempotencyKey) {
        Reservation reservation = ownedReservation(userId, reservationId, idempotencyKey);
        Optional<CheckoutResult> existing = readExisting(userId, reservationId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new DomainException(DomainException.Kind.CONFLICT, "Rezervasyon ödeme için aktif değil.");
        }
        // Zamanlayıcı henüz süpürmemiş olsa da süresi dolmuş tutma için tahsilat başlatılmaz.
        if (reservation.isDue(clock.instant())) {
            throw new DomainException(DomainException.Kind.CONFLICT, "Rezervasyonun ödeme süresi dolmuş.");
        }
        if (payments.findByReservationId(reservationId).stream()
                .anyMatch(payment -> payment.getStatus() != PaymentStatus.DECLINED)) {
            // Aynı anahtarlı eşzamanlı istek, yukarıdaki anahtar sorgusundan sonra commit etmiş olabilir.
            return readExisting(userId, reservationId, idempotencyKey).orElseThrow(() ->
                    new DomainException(DomainException.Kind.CONFLICT,
                            "Rezervasyon için başka bir ödeme girişimi var."));
        }
        Payment payment = Payment.create(reservationId, userId, idempotencyKey, reservation.getTotalPrice(), clock.instant());
        payments.save(payment);
        return new CheckoutResult(payment.getId(), payment.getStatus(), true, Optional.empty());
    }

    /**
     * A caller handling a uniqueness conflict can use this CDI entry point
     * after begin has rolled back. An empty result does not authorize charging.
     */
    public Optional<CheckoutResult> findExisting(UUID userId, UUID reservationId, String idempotencyKey) {
        ownedReservation(userId, reservationId, idempotencyKey);
        return readExisting(userId, reservationId, idempotencyKey);
    }

    /** Onayda ödeme, rezervasyon onayı ve bilet aynı transaction içinde birlikte yazılır. */
    public CheckoutResult recordProviderResult(UUID paymentId, Result result) {
        Payment payment = lockedPayment(paymentId);
        Instant now = clock.instant();
        Optional<TicketInfo> ticket = Optional.empty();
        switch (result.outcome()) {
            case DECLINED -> payment.decline(now);
            case UNAVAILABLE -> payment.markUnknown(now);
            case APPROVED -> ticket = confirmCharge(payment, result.reference(), now);
        }
        return new CheckoutResult(payment.getId(), payment.getStatus(), true, ticket);
    }

    /**
     * Tahsilat onaylandığı halde {@link #recordProviderResult} tamamlanamadığında kullanılır: yalnız ödemeyi
     * telafi bekliyor olarak işaretler. Ödeme zaten sonuçlanmışsa reddeder.
     */
    public CheckoutResult requireCompensation(UUID paymentId, String providerReference) {
        Payment payment = lockedPayment(paymentId);
        payment.requireCompensation(providerReference, clock.instant());
        return new CheckoutResult(payment.getId(), payment.getStatus(), true, Optional.empty());
    }

    private Optional<TicketInfo> confirmCharge(Payment payment, String reference, Instant now) {
        if (!reservationCheckout.tryConfirmPayment(payment.getReservationId(), reference, payment.getAmount())) {
            // Tahsilat gerçekleşti ama tutma iptal edilmiş veya süresi dolmuş.
            payment.requireCompensation(reference, now);
            return Optional.empty();
        }
        payment.approve(reference, now);
        Ticket ticket = Ticket.issue(payment, now);
        tickets.save(ticket);
        return Optional.of(info(ticket));
    }

    private Payment lockedPayment(UUID paymentId) {
        return payments.findByIdForUpdate(paymentId).orElseThrow(() ->
                new DomainException(DomainException.Kind.NOT_FOUND, "Ödeme girişimi bulunamadı."));
    }

    private static TicketInfo info(Ticket ticket) {
        return new TicketInfo(ticket.getId(), ticket.getCode(), ticket.getIssuedAt());
    }

    private Optional<CheckoutResult> readExisting(UUID userId, UUID reservationId, String idempotencyKey) {
        return payments.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(payment -> {
            if (!reservationId.equals(payment.getReservationId())) {
                throw new DomainException(DomainException.Kind.CONFLICT, "Ödeme anahtarı başka bir rezervasyona ait.");
            }
            Optional<TicketInfo> ticket = payment.getStatus() == PaymentStatus.APPROVED
                    ? tickets.findByPaymentId(payment.getId()).filter(Ticket::isValid).map(CheckoutTransactions::info)
                    : Optional.empty();
            return new CheckoutResult(payment.getId(), payment.getStatus(), false, ticket);
        });
    }

    private Reservation ownedReservation(UUID userId, UUID reservationId, String idempotencyKey) {
        if (userId == null) {
            throw new DomainException(DomainException.Kind.UNAUTHENTICATED, "Oturum gerekli.");
        }
        if (reservationId == null || idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.length() > 255) {
            throw new DomainException(DomainException.Kind.VALIDATION, "Rezervasyon kimliği ve geçerli ödeme anahtarı gerekli.");
        }
        return reservations.findOwned(reservationId, userId, false).orElseThrow(() -> reservations.exists(reservationId)
                ? new DomainException(DomainException.Kind.FORBIDDEN, "Bu işleme erişim izniniz yok.")
                : new DomainException(DomainException.Kind.NOT_FOUND, "Rezervasyon bulunamadı."));
    }
}
