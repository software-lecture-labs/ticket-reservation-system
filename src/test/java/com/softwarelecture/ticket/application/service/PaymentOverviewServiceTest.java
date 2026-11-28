package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.Refund;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.Ticket;
import com.softwarelecture.ticket.domain.repository.PaymentRepository;
import com.softwarelecture.ticket.domain.repository.RefundRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.TicketRepository;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentOverviewServiceTest {
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private static final UUID OWNER = new UUID(0, 1);
    private static final BigDecimal AMOUNT = new BigDecimal("125.50");

    private final Reservation reservation =
            Reservation.create(OWNER, 1L, "Ada", "ada@example.com", 1, AMOUNT, NOW);
    private final List<Payment> payments = new ArrayList<>();
    private final List<Refund> refunds = new ArrayList<>();
    private Ticket ticket;

    private final PaymentOverviewService service = new PaymentOverviewService(
            stub(ReservationRepository.class, (method, arguments) -> switch (method) {
                case "findOwned" -> Optional.of(reservation).filter(found ->
                        found.getId().equals(arguments[0]) && found.getUserId().equals(arguments[1]));
                case "exists" -> reservation.getId().equals(arguments[0]);
                default -> throw new UnsupportedOperationException(method);
            }),
            stub(PaymentRepository.class, (method, arguments) -> List.copyOf(payments)),
            stub(TicketRepository.class, (method, arguments) -> Optional.ofNullable(ticket)),
            stub(RefundRepository.class, (method, arguments) -> List.copyOf(refunds)));

    @Test
    void onlyTheOwnerCanReadAReservationsPayment() {
        assertKind(DomainException.Kind.UNAUTHENTICATED, () -> service.find(null, reservation.getId()));
        assertKind(DomainException.Kind.VALIDATION, () -> service.find(OWNER, null));
        assertKind(DomainException.Kind.FORBIDDEN, () -> service.find(new UUID(0, 2), reservation.getId()));
        assertKind(DomainException.Kind.NOT_FOUND, () -> service.find(OWNER, new UUID(0, 3)));
    }

    @Test
    void unpaidReservationHasNoPayment() {
        PaymentOverview overview = service.find(OWNER, reservation.getId());

        assertNull(overview.paymentId());
        assertNull(overview.payment());
        assertEquals(0, overview.declinedPayments());
    }

    @Test
    void declinedAttemptsAreCountedAndTheLiveAttemptWins() {
        Payment declined = payment("first", NOW);
        declined.decline(NOW);

        PaymentOverview afterDecline = service.find(OWNER, reservation.getId());
        assertEquals(PaymentStatus.DECLINED, afterDecline.payment());
        assertEquals(1, afterDecline.declinedPayments());

        Payment approved = payment("second", NOW.plusSeconds(1));
        approved.approve("charge", NOW.plusSeconds(1));
        ticket = Ticket.issue(approved, NOW.plusSeconds(1));
        PaymentOverview paid = service.find(OWNER, reservation.getId());

        assertEquals(approved.getId(), paid.paymentId());
        assertEquals(PaymentStatus.APPROVED, paid.payment());
        assertEquals(ticket.getCode(), paid.ticket().code());
        assertEquals(1, paid.declinedPayments());
        assertNull(paid.refund());
    }

    @Test
    void refundStateIsReportedAndAnInvalidatedTicketIsHidden() {
        Payment approved = payment("first", NOW);
        approved.approve("charge", NOW);
        ticket = Ticket.issue(approved, NOW);
        Refund declined = Refund.request(approved, OWNER, "refund-one", NOW);
        declined.decline(NOW);
        refunds.add(declined);

        PaymentOverview afterDecline = service.find(OWNER, reservation.getId());
        assertEquals(RefundStatus.DECLINED, afterDecline.refund());
        assertEquals(1, afterDecline.declinedRefunds());

        Refund completed = Refund.request(approved, OWNER, "refund-two", NOW.plusSeconds(1));
        completed.approveByProvider("refund", NOW.plusSeconds(1));
        completed.complete(NOW.plusSeconds(1));
        refunds.add(completed);
        ticket.invalidate(NOW.plusSeconds(1));
        PaymentOverview refunded = service.find(OWNER, reservation.getId());

        assertEquals(RefundStatus.COMPLETED, refunded.refund());
        assertEquals(1, refunded.declinedRefunds());
        assertNull(refunded.ticket());
    }

    private Payment payment(String key, Instant createdAt) {
        Payment payment = Payment.create(reservation.getId(), OWNER, key, AMOUNT, createdAt);
        payments.add(payment);
        return payment;
    }

    private static void assertKind(DomainException.Kind kind, Runnable action) {
        assertEquals(kind, assertThrows(DomainException.class, action::run).getKind());
    }

    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> answer.apply(method.getName(), arguments)));
    }
}
