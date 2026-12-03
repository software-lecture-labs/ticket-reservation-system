package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.CheckoutResult;
import com.softwarelecture.ticket.application.dto.RefundResult;
import com.softwarelecture.ticket.application.port.ReservationCheckout;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.Ticket;
import com.softwarelecture.ticket.domain.port.PaymentGateway;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Outcome;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Result;
import com.softwarelecture.ticket.domain.repository.PaymentRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.TicketRepository;
import jakarta.persistence.PersistenceException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class CheckoutTransactionsTest {
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID OTHER_USER = new UUID(0, 2);
    private static final String KEY = "checkout-one";
    private final Reservation first = reservation();
    private final Reservation second = reservation();
    private final InMemoryPayments payments = new InMemoryPayments();
    private Ticket storedTicket;
    private boolean payable = true;
    private final List<UUID> confirmedReservations = new ArrayList<>();
    private final CheckoutTransactions checkout = transactionsAt(NOW);

    private CheckoutTransactions transactionsAt(Instant now) {
        return new CheckoutTransactions(new OwnedReservations(), payments, new StoredTickets(),
                Clock.fixed(now, ZoneOffset.UTC), new Confirmations());
    }

    @Test
    void createsPendingAttemptWithStoredReservationTotal() {
        CheckoutResult result = checkout.begin(OWNER, first.getId(), KEY);
        Payment payment = payments.rows.getFirst();

        assertEquals(new BigDecimal("251.00"), payment.getAmount());
        assertEquals(OWNER, payment.getUserId());
        assertEquals(first.getId(), payment.getReservationId());
        assertEquals(KEY, payment.getIdempotencyKey());
        assertEquals(NOW, payment.getCreatedAt());
        assertEquals(payment.getId(), result.paymentId());
        assertEquals(PaymentStatus.PENDING, result.status());
        assertTrue(result.newAttempt());
        assertTrue(result.ticket().isEmpty());
    }

    @Test
    void rejectsNonOwner() {
        assertKind(DomainException.Kind.FORBIDDEN, () -> checkout.begin(OTHER_USER, first.getId(), KEY));
        assertTrue(payments.rows.isEmpty());
    }

    @Test
    void rejectsMissingReservation() {
        assertKind(DomainException.Kind.NOT_FOUND, () -> checkout.begin(OWNER, new UUID(0, 3), KEY));
        assertTrue(payments.rows.isEmpty());
    }

    @Test
    void ownershipIsRequiredForReplay() {
        checkout.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.FORBIDDEN, () -> checkout.begin(OTHER_USER, first.getId(), KEY));
        assertEquals(1, payments.rows.size());
    }

    @Test
    void ownershipIsRequiredForRecoveryReads() {
        checkout.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.FORBIDDEN, () -> checkout.findExisting(OTHER_USER, first.getId(), KEY));
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("invalidKeys")
    void rejectsInvalidKeys(String key) {
        assertKind(DomainException.Kind.VALIDATION, () -> checkout.begin(OWNER, first.getId(), key));
        assertTrue(payments.rows.isEmpty());
    }

    static Stream<String> invalidKeys() {
        return Stream.of(" ", "a".repeat(256));
    }

    @Test
    void rejectsUnauthenticatedUser() {
        assertKind(DomainException.Kind.UNAUTHENTICATED, () -> checkout.begin(null, first.getId(), KEY));
        assertTrue(payments.rows.isEmpty());
    }

    @Test
    void replaysSameKeyWithoutCreatingSecondAttempt() {
        CheckoutResult initial = checkout.begin(OWNER, first.getId(), KEY);

        CheckoutResult replay = checkout.begin(OWNER, first.getId(), KEY);

        assertEquals(initial.paymentId(), replay.paymentId());
        assertEquals(PaymentStatus.PENDING, replay.status());
        assertFalse(replay.newAttempt());
        assertTrue(replay.ticket().isEmpty());
        assertEquals(1, payments.rows.size());
    }

    @Test
    void recoveryReadReturnsTheSameResultAsAReplay() {
        checkout.begin(OWNER, first.getId(), KEY);
        CheckoutResult replay = checkout.begin(OWNER, first.getId(), KEY);

        assertEquals(Optional.of(replay), checkout.findExisting(OWNER, first.getId(), KEY));
    }

    @Test
    void rejectsSameKeyForDifferentReservation() {
        checkout.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> checkout.begin(OWNER, second.getId(), KEY));
        assertEquals(1, payments.rows.size());
    }

    @Test
    void recoveryReadRejectsSameKeyForDifferentReservation() {
        checkout.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> checkout.findExisting(OWNER, second.getId(), KEY));
    }

    @Test
    void replaysAConcurrentWinnerThatCommittedAfterTheKeyLookup() {
        CheckoutResult winner = checkout.begin(OWNER, first.getId(), KEY);
        payments.hiddenKeyReads = 1;

        CheckoutResult replay = checkout.begin(OWNER, first.getId(), KEY);

        assertEquals(winner.paymentId(), replay.paymentId());
        assertFalse(replay.newAttempt());
        assertEquals(1, payments.rows.size());
    }

    @Test
    void concurrentWinnerBlocksAnotherKeyForTheSameReservation() {
        checkout.begin(OWNER, first.getId(), KEY);
        payments.hiddenKeyReads = 1;

        assertKind(DomainException.Kind.CONFLICT, () -> checkout.begin(OWNER, first.getId(), "another-key"));
    }

    @Test
    void differentKeyIsRejectedWhileAnAttemptIsLive() {
        checkout.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> checkout.begin(OWNER, first.getId(), "another-key"));
    }

    @Test
    void originalKeyReplaysTheDecline() {
        checkout.begin(OWNER, first.getId(), KEY);
        payments.rows.getFirst().decline(NOW);

        assertEquals(PaymentStatus.DECLINED, checkout.begin(OWNER, first.getId(), KEY).status());
    }

    @Test
    void differentKeyStartsANewAttemptAfterADefinitiveDecline() {
        checkout.begin(OWNER, first.getId(), KEY);
        payments.rows.getFirst().decline(NOW);

        assertTrue(checkout.begin(OWNER, first.getId(), "another-key").newAttempt());
        assertEquals(2, payments.rows.size());
    }

    @Test
    void approvedPaymentWithoutAStoredTicketShowsNoTicket() {
        approvedAttempt();

        assertTrue(checkout.findExisting(OWNER, first.getId(), KEY).orElseThrow().ticket().isEmpty());
    }

    @Test
    void approvedReplayReturnsOnlyTheStoredTicketInformation() {
        storedTicket = Ticket.issue(approvedAttempt(), NOW);

        CheckoutResult replay = checkout.begin(OWNER, first.getId(), KEY);

        assertEquals(PaymentStatus.APPROVED, replay.status());
        assertFalse(replay.newAttempt());
        assertEquals(new CheckoutResult.TicketInfo(storedTicket.getId(), storedTicket.getCode(), NOW),
                replay.ticket().orElseThrow());
    }

    @Test
    void replayHidesInvalidatedTicketWithoutChargingOrChangingPaymentHistory() {
        Payment payment = approvedAttempt();
        Ticket invalidatedTicket = Ticket.issue(payment, NOW);
        String originalCode = invalidatedTicket.getCode();
        invalidatedTicket.invalidate(NOW.plusSeconds(1));
        storedTicket = invalidatedTicket;
        PaymentGateway gateway = new PaymentGateway() {
            @Override
            public Result charge(UUID operationId, BigDecimal amount) {
                return fail("Checkout replay must not charge the provider.");
            }

            @Override
            public Result refund(UUID operationId, String paymentReference, BigDecimal amount) {
                return fail("Checkout replay must not refund the provider.");
            }
        };
        RefundService noCompensation = new RefundService() {
            @Override
            public RefundResult compensate(UUID paymentId) {
                return fail("An approved checkout must not be compensated.");
            }
        };

        CheckoutResult replay = new CheckoutService(checkout, payments, gateway, noCompensation)
                .checkout(OWNER, first.getId(), KEY);

        assertEquals(payment.getId(), replay.paymentId());
        assertEquals(PaymentStatus.APPROVED, replay.status());
        assertFalse(replay.newAttempt());
        assertTrue(replay.ticket().isEmpty());
        assertEquals(Optional.of(replay), checkout.findExisting(OWNER, first.getId(), KEY));
        assertEquals(List.of(payment), payments.rows);
        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
        assertSame(invalidatedTicket, storedTicket);
        assertEquals(originalCode, storedTicket.getCode());
    }

    @Test
    void rejectsNewAttemptForCancelledReservation() {
        first.cancel(NOW);
        assertKind(DomainException.Kind.CONFLICT, () -> checkout.begin(OWNER, first.getId(), KEY));
        assertTrue(payments.rows.isEmpty());
    }

    @Test
    void writeFailurePropagates() {
        PersistenceException failure = new PersistenceException("Write failed");
        payments.writeFailure = failure;

        assertSame(failure, assertThrows(PersistenceException.class, () -> checkout.begin(OWNER, first.getId(), KEY)));
        assertEquals(1, payments.keyReads);
    }

    @Test
    void separateReadAfterAWriteFailureFindsNoAttempt() {
        payments.writeFailure = new PersistenceException("Write failed");
        assertThrows(PersistenceException.class, () -> checkout.begin(OWNER, first.getId(), KEY));

        assertTrue(checkout.findExisting(OWNER, first.getId(), KEY).isEmpty());
        assertEquals(2, payments.keyReads);
    }

    @Test
    void recordsADecisiveDecline() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);

        CheckoutResult decline = checkout.recordProviderResult(attempt.paymentId(), new Result(Outcome.DECLINED, null));

        assertEquals(PaymentStatus.DECLINED, decline.status());
        assertEquals(PaymentStatus.DECLINED, checkout.findExisting(OWNER, first.getId(), KEY).orElseThrow().status());
    }

    @Test
    void recordsAnAmbiguousResultAsUnknownWithoutATicket() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);

        CheckoutResult unavailable = checkout.recordProviderResult(
                attempt.paymentId(), new Result(Outcome.UNAVAILABLE, null));

        assertEquals(PaymentStatus.UNKNOWN, unavailable.status());
        assertTrue(unavailable.ticket().isEmpty());
    }

    @Test
    void unknownAttemptBlocksAReplacementKey() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);
        checkout.recordProviderResult(attempt.paymentId(), new Result(Outcome.UNAVAILABLE, null));

        assertKind(DomainException.Kind.CONFLICT, () -> checkout.begin(OWNER, first.getId(), "replacement-key"));
    }

    @Test
    void approvalConfirmsTheReservationAndIssuesATicket() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);

        CheckoutResult result = checkout.recordProviderResult(
                attempt.paymentId(), new Result(Outcome.APPROVED, "provider-reference"));

        assertEquals(PaymentStatus.APPROVED, result.status());
        assertEquals("provider-reference", payments.rows.getFirst().getProviderReference());
        assertEquals(List.of(first.getId()), confirmedReservations);
        assertEquals(storedTicket.getCode(), result.ticket().orElseThrow().code());
    }

    @Test
    void issuedTicketIsReturnedByARecoveryRead() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);
        CheckoutResult result = checkout.recordProviderResult(
                attempt.paymentId(), new Result(Outcome.APPROVED, "provider-reference"));

        assertEquals(result.ticket(), checkout.findExisting(OWNER, first.getId(), KEY).orElseThrow().ticket());
    }

    @Test
    void approvalForAHoldThatCanNoLongerBePaidRequiresCompensationWithoutATicket() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);
        payable = false;

        CheckoutResult result = checkout.recordProviderResult(
                attempt.paymentId(), new Result(Outcome.APPROVED, "provider-reference"));

        assertEquals(PaymentStatus.COMPENSATION_REQUIRED, result.status());
        assertEquals("provider-reference", payments.rows.getFirst().getProviderReference());
        assertTrue(result.ticket().isEmpty());
        assertNull(storedTicket);
    }

    @Test
    void compensationFallbackMarksAnUnresolvedPayment() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);

        assertEquals(PaymentStatus.COMPENSATION_REQUIRED,
                checkout.requireCompensation(attempt.paymentId(), "provider-reference").status());
    }

    @Test
    void compensationFallbackDoesNotApplyToAResolvedPayment() {
        CheckoutResult attempt = checkout.begin(OWNER, first.getId(), KEY);
        checkout.requireCompensation(attempt.paymentId(), "provider-reference");

        assertKind(DomainException.Kind.CONFLICT,
                () -> checkout.requireCompensation(attempt.paymentId(), "provider-reference"));
    }

    @Test
    void compensationFallbackReportsAnUnknownPayment() {
        assertKind(DomainException.Kind.NOT_FOUND,
                () -> checkout.requireCompensation(new UUID(0, 9), "provider-reference"));
    }

    @Test
    void doesNotStartAChargeForAnExpiredHoldThatWasNotSweptYet() {
        CheckoutTransactions afterDeadline = transactionsAt(NOW.plus(Reservation.HOLD_DURATION));

        assertKind(DomainException.Kind.CONFLICT, () -> afterDeadline.begin(OWNER, first.getId(), KEY));
        assertTrue(payments.rows.isEmpty());
    }

    private Payment approvedAttempt() {
        checkout.begin(OWNER, first.getId(), KEY);
        Payment payment = payments.rows.getFirst();
        payment.approve("fake-reference", NOW);
        return payment;
    }

    private static Reservation reservation() {
        return Reservation.create(OWNER, 1L, "Ada", "ada@example.com", 2, new BigDecimal("125.50"), NOW);
    }

    private static void assertKind(DomainException.Kind kind, Runnable action) {
        assertEquals(kind, assertThrows(DomainException.class, action::run).getKind());
    }

    private final class OwnedReservations implements ReservationRepository {
        @Override
        public Optional<Reservation> findOwned(UUID id, UUID userId, boolean forUpdate) {
            assertFalse(forUpdate);
            return List.of(first, second).stream()
                    .filter(reservation -> reservation.getId().equals(id) && reservation.getUserId().equals(userId))
                    .findFirst();
        }

        @Override
        public boolean exists(UUID id) {
            return first.getId().equals(id) || second.getId().equals(id);
        }

        @Override
        public void save(Reservation reservation) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Long> findOwnedEventId(UUID id, UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Long> findEventId(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Reservation> findByIdForUpdate(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Reservation> findDueForEventForUpdate(Long eventId, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UUID> findDueIds(Instant now, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Reservation> findPageByOwner(UUID userId, int offset, int size) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countByOwner(UUID userId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class InMemoryPayments implements PaymentRepository {
        private final List<Payment> rows = new ArrayList<>();
        private PersistenceException writeFailure;
        private int keyReads;
        /** Henüz commit edilmemiş kaydı görmeyen anahtar sorgularını taklit eder. */
        private int hiddenKeyReads;

        @Override
        public void save(Payment payment) {
            if (writeFailure != null) {
                throw writeFailure;
            }
            rows.add(payment);
        }

        @Override
        public Optional<Payment> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey) {
            keyReads++;
            if (hiddenKeyReads > 0) {
                hiddenKeyReads--;
                return Optional.empty();
            }
            return rows.stream().filter(payment -> payment.getUserId().equals(userId)
                    && payment.getIdempotencyKey().equals(idempotencyKey)).findFirst();
        }

        @Override
        public List<Payment> findByReservationId(UUID reservationId) {
            return rows.stream().filter(payment -> payment.getReservationId().equals(reservationId)).toList();
        }

        @Override
        public Optional<Payment> findById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Payment> findByIdForUpdate(UUID id) {
            return rows.stream().filter(payment -> payment.getId().equals(id)).findFirst();
        }
    }

    private final class Confirmations implements ReservationCheckout {
        @Override
        public boolean tryConfirmPayment(UUID reservationId, String paymentReference, BigDecimal paidAmount) {
            assertEquals(new BigDecimal("251.00"), paidAmount);
            if (payable) {
                confirmedReservations.add(reservationId);
            }
            return payable;
        }

        @Override
        public Reservation confirmPayment(UUID reservationId, String paymentReference, BigDecimal paidAmount) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Reservation completeRefund(UUID reservationId, String paymentReference) {
            throw new UnsupportedOperationException();
        }
    }

    private final class StoredTickets implements TicketRepository {
        @Override
        public Optional<Ticket> findByPaymentId(UUID paymentId) {
            return Optional.ofNullable(storedTicket).filter(ticket -> ticket.getPaymentId().equals(paymentId));
        }

        @Override
        public void save(Ticket ticket) {
            storedTicket = ticket;
        }

        @Override
        public Optional<Ticket> findById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Ticket> findByReservationId(UUID reservationId) {
            throw new UnsupportedOperationException();
        }
    }
}
