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
    void visitorCannotReadAPayment() {
        assertKind(DomainException.Kind.UNAUTHENTICATED, () -> service.find(null, reservation.getId()));
    }

    @Test
    void reservationNumberIsRequired() {
        assertKind(DomainException.Kind.VALIDATION, () -> service.find(OWNER, null));
    }

    @Test
    void anotherUserCannotReadTheOwnersPayment() {
        assertKind(DomainException.Kind.FORBIDDEN, () -> service.find(new UUID(0, 2), reservation.getId()));
    }

    @Test
    void unknownReservationIsNotFound() {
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
    void declinedAttemptIsReportedAndCounted() {
        payment("first", NOW).decline(NOW);

        PaymentOverview overview = service.find(OWNER, reservation.getId());

        assertEquals(PaymentStatus.DECLINED, overview.payment());
        assertEquals(1, overview.declinedPayments());
    }

    @Test
    void approvedAttemptAfterADeclineIsShownWithItsTicket() {
        payment("first", NOW).decline(NOW);
        Payment approved = payment("second", NOW.plusSeconds(1));
        approved.approve("charge", NOW.plusSeconds(1));
        ticket = Ticket.issue(approved, NOW.plusSeconds(1));

        PaymentOverview overview = service.find(OWNER, reservation.getId());

        assertEquals(approved.getId(), overview.paymentId());
        assertEquals(PaymentStatus.APPROVED, overview.payment());
        assertEquals(ticket.getCode(), overview.ticket().code());
        assertEquals(1, overview.declinedPayments());
        assertNull(overview.refund());
    }

    @Test
    void declinedRefundIsReportedAndCounted() {
        Payment approved = paidWithTicket();
        declinedRefund(approved);

        PaymentOverview overview = service.find(OWNER, reservation.getId());

        assertEquals(RefundStatus.DECLINED, overview.refund());
        assertEquals(1, overview.declinedRefunds());
    }

    @Test
    void completedRefundAfterADeclineIsShownAndTheInvalidatedTicketIsHidden() {
        Payment approved = paidWithTicket();
        declinedRefund(approved);
        Refund completed = Refund.request(approved, OWNER, "refund-two", NOW.plusSeconds(1));
        completed.approveByProvider("refund", NOW.plusSeconds(1));
        completed.complete(NOW.plusSeconds(1));
        refunds.add(completed);
        ticket.invalidate(NOW.plusSeconds(1));

        PaymentOverview overview = service.find(OWNER, reservation.getId());

        assertEquals(RefundStatus.COMPLETED, overview.refund());
        assertEquals(1, overview.declinedRefunds());
        assertNull(overview.ticket());
    }

    private Payment paidWithTicket() {
        Payment approved = payment("first", NOW);
        approved.approve("charge", NOW);
        ticket = Ticket.issue(approved, NOW);
        return approved;
    }

    private void declinedRefund(Payment approved) {
        Refund declined = Refund.request(approved, OWNER, "refund-one", NOW);
        declined.decline(NOW);
        refunds.add(declined);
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
