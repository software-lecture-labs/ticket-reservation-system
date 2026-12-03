package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.RefundResult;
import com.softwarelecture.ticket.application.port.ReservationCheckout;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.Refund;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.Ticket;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Outcome;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Result;
import com.softwarelecture.ticket.domain.repository.PaymentRepository;
import com.softwarelecture.ticket.domain.repository.RefundRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.TicketRepository;
import jakarta.persistence.PersistenceException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefundTransactionsTest {
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID OTHER_USER = new UUID(0, 2);
    private static final UUID RESERVATION_ID = new UUID(0, 3);
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private static final BigDecimal AMOUNT = new BigDecimal("125.50");
    private static final String KEY = "refund-key";
    private final InMemoryPayments payments = new InMemoryPayments();
    private final InMemoryRefunds refunds = new InMemoryRefunds();
    private final Reservation reservation = confirmedReservation();
    private final List<String> completedReferences = new ArrayList<>();
    private Ticket ticket;
    private final RefundTransactions transactions = new RefundTransactions(payments, refunds,
            Clock.fixed(NOW, ZoneOffset.UTC), stub(ReservationRepository.class, "findOwned",
                    arguments -> Optional.of(reservation)),
            stub(ReservationCheckout.class, "completeRefund", arguments -> {
                completedReferences.add((String) arguments[1]);
                return reservation;
            }),
            stub(TicketRepository.class, "findByPaymentId", arguments -> Optional.ofNullable(ticket)));

    @BeforeEach
    void cancelThePaidReservation() {
        reservation.cancel(NOW);
    }

    @Test
    void asksForARefundOnlyAfterTheOwnerCancelledTheReservation() {
        Payment payment = approvedPayment();
        reservation.completeRefund("charge");

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, payment.getId(), KEY));
        assertTrue(refunds.rows.isEmpty());
    }

    @Test
    void completionReleasesTheReservationAndInvalidatesTheTicket() {
        RefundResult attempt = providerApprovedRefundWithTicket();

        assertEquals(RefundStatus.COMPLETED, transactions.complete(attempt.refundId()).status());
        assertEquals(List.of("charge"), completedReferences);
        assertFalse(ticket.isValid());
    }

    @Test
    void repeatedCompletionReleasesTheReservationOnlyOnce() {
        RefundResult attempt = providerApprovedRefundWithTicket();
        transactions.complete(attempt.refundId());

        assertEquals(RefundStatus.COMPLETED, transactions.complete(attempt.refundId()).status());
        assertEquals(List.of("charge"), completedReferences);
    }

    @Test
    void completionRequiresProviderApproval() {
        Payment payment = approvedPayment();
        RefundResult attempt = transactions.begin(OWNER, payment.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.complete(attempt.refundId()));
        assertTrue(completedReferences.isEmpty());
    }

    @Test
    void completionReportsAnUnknownRefund() {
        assertKind(DomainException.Kind.NOT_FOUND, () -> transactions.complete(new UUID(0, 9)));
        assertTrue(completedReferences.isEmpty());
    }

    @Test
    void compensationCompletesWithoutTouchingTheReservation() {
        Payment payment = pendingPayment();
        payment.requireCompensation("charge", NOW);
        RefundResult attempt = transactions.beginCompensation(payment.getId());
        transactions.recordProviderResult(attempt.refundId(), new Result(Outcome.APPROVED, "refund-reference"));

        assertEquals(RefundStatus.COMPLETED, transactions.complete(attempt.refundId()).status());
        assertTrue(completedReferences.isEmpty());
    }

    @Test
    void createsPendingNormalRefundUsingStoredPaymentAmount() {
        Payment payment = approvedPayment();
        RefundResult result = transactions.begin(OWNER, payment.getId(), KEY);
        Refund refund = refunds.rows.getFirst();

        assertEquals(result.refundId(), refund.getId());
        assertTrue(result.newAttempt());
        assertEquals(RefundStatus.PENDING, result.status());
        assertTrue(result.providerReference().isEmpty());
        assertEquals(Refund.Type.NORMAL, refund.getType());
        assertEquals(payment.getId(), refund.getPaymentId());
        assertEquals(AMOUNT, refund.getAmount());
        assertEquals(OWNER, refund.getRequestedByUserId());
        assertEquals(KEY, refund.getIdempotencyKey());
        assertEquals(NOW, refund.getCreatedAt());
        assertEquals(List.of(payment.getId()), payments.lockedIds);
    }

    @Test
    void createsCompensationUsingAServerGeneratedKey() {
        Payment payment = compensationRequiredPayment();

        RefundResult initial = transactions.beginCompensation(payment.getId());
        Refund refund = refunds.rows.getFirst();

        assertTrue(initial.newAttempt());
        assertEquals(RefundStatus.PENDING, initial.status());
        assertEquals(Refund.Type.COMPENSATION, refund.getType());
        assertNull(refund.getRequestedByUserId());
        assertEquals("compensation:" + payment.getId(), refund.getIdempotencyKey());
        assertEquals(AMOUNT, refund.getAmount());
    }

    @Test
    void compensationReplayReturnsTheSameRefund() {
        Payment payment = compensationRequiredPayment();
        RefundResult initial = transactions.beginCompensation(payment.getId());

        RefundResult replay = transactions.beginCompensation(payment.getId());

        assertEquals(initial.refundId(), replay.refundId());
        assertFalse(replay.newAttempt());
        assertEquals(1, refunds.rows.size());
    }

    @Test
    void compensationRecoveryReadReturnsTheSameResultAsAReplay() {
        Payment payment = compensationRequiredPayment();
        transactions.beginCompensation(payment.getId());
        RefundResult replay = transactions.beginCompensation(payment.getId());

        assertEquals(Optional.of(replay), transactions.findExistingCompensation(payment.getId()));
    }

    @Test
    void rejectsAnotherUser() {
        Payment payment = approvedPayment();

        assertKind(DomainException.Kind.FORBIDDEN, () -> transactions.begin(OTHER_USER, payment.getId(), KEY));
        assertTrue(refunds.rows.isEmpty());
    }

    @Test
    void rejectsAnUnauthenticatedUser() {
        Payment payment = approvedPayment();

        assertKind(DomainException.Kind.UNAUTHENTICATED, () -> transactions.begin(null, payment.getId(), KEY));
        assertTrue(refunds.rows.isEmpty());
    }

    @ParameterizedTest
    @MethodSource("invalidKeys")
    void rejectsAnInvalidKey(String key) {
        Payment payment = approvedPayment();

        assertKind(DomainException.Kind.VALIDATION, () -> transactions.begin(OWNER, payment.getId(), key));
        assertTrue(refunds.rows.isEmpty());
    }

    static Stream<String> invalidKeys() {
        return Stream.of(" ", "x".repeat(256));
    }

    @Test
    void rejectsNormalRefundForPaymentThatIsNotApproved() {
        Payment payment = pendingPayment();
        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, payment.getId(), KEY));
        assertTrue(refunds.rows.isEmpty());
    }

    @Test
    void rejectsCompensationForPaymentThatDoesNotRequireIt() {
        Payment payment = approvedPayment();
        assertKind(DomainException.Kind.CONFLICT, () -> transactions.beginCompensation(payment.getId()));
        assertTrue(refunds.rows.isEmpty());
    }

    @Test
    void replaysSameKeyWithoutCreatingAnotherRefund() {
        Payment payment = approvedPayment();
        RefundResult initial = transactions.begin(OWNER, payment.getId(), KEY);

        RefundResult replay = transactions.begin(OWNER, payment.getId(), KEY);

        assertEquals(initial.refundId(), replay.refundId());
        assertFalse(replay.newAttempt());
        assertEquals(1, refunds.rows.size());
    }

    @Test
    void recoveryReadReturnsTheSameResultAsAReplay() {
        Payment payment = approvedPayment();
        transactions.begin(OWNER, payment.getId(), KEY);
        RefundResult replay = transactions.begin(OWNER, payment.getId(), KEY);

        assertEquals(Optional.of(replay), transactions.findExisting(OWNER, payment.getId(), KEY));
    }

    @Test
    void rejectsSameKeyForAnotherPayment() {
        Payment first = approvedPayment();
        Payment second = approvedPayment();
        transactions.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, second.getId(), KEY));
        assertEquals(1, refunds.rows.size());
    }

    @Test
    void recoveryReadRejectsSameKeyForAnotherPayment() {
        Payment first = approvedPayment();
        Payment second = approvedPayment();
        transactions.begin(OWNER, first.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.findExisting(OWNER, second.getId(), KEY));
    }

    @Test
    void activeRefundBlocksAnotherKey() {
        Payment payment = approvedPayment();
        transactions.begin(OWNER, payment.getId(), KEY);

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, payment.getId(), "second-key"));
    }

    @Test
    void completedRefundBlocksAnotherKey() {
        Payment payment = completedRefundPayment();

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, payment.getId(), "second-key"));
        assertEquals(1, refunds.rows.size());
    }

    @Test
    void completedRefundIsReplayedWithItsReference() {
        Payment payment = completedRefundPayment();

        RefundResult replay = transactions.begin(OWNER, payment.getId(), KEY);

        assertEquals(RefundStatus.COMPLETED, replay.status());
        assertEquals(Optional.of("refund-reference"), replay.providerReference());
        assertFalse(replay.newAttempt());
    }

    @Test
    void unknownProviderOutcomeBlocksAnotherKey() {
        Payment payment = unknownRefundPayment();

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.begin(OWNER, payment.getId(), "replacement-key"));
        assertEquals(1, refunds.rows.size());
    }

    @Test
    void originalKeyReplaysTheUnknownOutcome() {
        Payment payment = unknownRefundPayment();

        assertEquals(RefundStatus.UNKNOWN, transactions.begin(OWNER, payment.getId(), KEY).status());
    }

    @Test
    void originalKeyReplaysADefinitiveDecline() {
        Payment payment = declinedRefundPayment();

        assertEquals(RefundStatus.DECLINED, transactions.begin(OWNER, payment.getId(), KEY).status());
    }

    @Test
    void newKeyStartsANewRefundAfterADefinitiveDecline() {
        Payment payment = declinedRefundPayment();

        assertTrue(transactions.begin(OWNER, payment.getId(), "second-key").newAttempt());
        assertEquals(2, refunds.rows.size());
    }

    @Test
    void writeFailurePropagatesWithoutRecoveryInTheFailedCall() {
        Payment payment = approvedPayment();
        PersistenceException failure = new PersistenceException("Insert failed");
        refunds.writeFailure = failure;

        assertSame(failure, assertThrows(PersistenceException.class, () -> transactions.begin(OWNER, payment.getId(), KEY)));
        assertEquals(1, refunds.keyReads);
    }

    @Test
    void separateReadAfterAWriteFailureFindsNoRefund() {
        Payment payment = approvedPayment();
        refunds.writeFailure = new PersistenceException("Insert failed");
        assertThrows(PersistenceException.class, () -> transactions.begin(OWNER, payment.getId(), KEY));

        assertTrue(transactions.findExisting(OWNER, payment.getId(), KEY).isEmpty());
        assertEquals(2, refunds.keyReads);
    }

    @Test
    void recordsProviderApprovalWithoutCompleting() {
        Payment payment = approvedPayment();
        RefundResult attempt = transactions.begin(OWNER, payment.getId(), KEY);

        RefundResult approved = transactions.recordProviderResult(
                attempt.refundId(), new Result(Outcome.APPROVED, "provider-refund-reference"));

        assertEquals(RefundStatus.PROVIDER_APPROVED, approved.status());
        assertEquals(Optional.of("provider-refund-reference"), approved.providerReference());
    }

    @Test
    void secondApprovalIsRejectedAndTheOriginalReferenceIsKept() {
        Payment payment = approvedPayment();
        RefundResult attempt = transactions.begin(OWNER, payment.getId(), KEY);
        transactions.recordProviderResult(attempt.refundId(), new Result(Outcome.APPROVED, "provider-refund-reference"));

        assertKind(DomainException.Kind.CONFLICT, () -> transactions.recordProviderResult(
                attempt.refundId(), new Result(Outcome.APPROVED, "another-reference")));
        assertEquals("provider-refund-reference", refunds.rows.getFirst().getProviderReference());
    }

    private RefundResult providerApprovedRefundWithTicket() {
        Payment payment = approvedPayment();
        ticket = Ticket.issue(payment, NOW);
        RefundResult attempt = transactions.begin(OWNER, payment.getId(), KEY);
        transactions.recordProviderResult(attempt.refundId(), new Result(Outcome.APPROVED, "refund-reference"));
        return attempt;
    }

    private Payment compensationRequiredPayment() {
        Payment payment = pendingPayment();
        payment.requireCompensation("charge", NOW);
        return payment;
    }

    private Payment completedRefundPayment() {
        Payment payment = approvedPayment();
        transactions.begin(OWNER, payment.getId(), KEY);
        Refund refund = refunds.rows.getFirst();
        refund.approveByProvider("refund-reference", NOW);
        refund.complete(NOW);
        return payment;
    }

    private Payment unknownRefundPayment() {
        Payment payment = approvedPayment();
        RefundResult pending = transactions.begin(OWNER, payment.getId(), KEY);
        transactions.recordProviderResult(pending.refundId(), new Result(Outcome.UNAVAILABLE, null));
        return payment;
    }

    private Payment declinedRefundPayment() {
        Payment payment = approvedPayment();
        transactions.begin(OWNER, payment.getId(), KEY);
        refunds.rows.getFirst().decline(NOW);
        return payment;
    }

    private Payment pendingPayment() {
        Payment payment = Payment.create(RESERVATION_ID, OWNER, "payment-key", AMOUNT, NOW);
        payments.rows.add(payment);
        return payment;
    }

    private Payment approvedPayment() {
        Payment payment = pendingPayment();
        payment.approve("charge", NOW);
        return payment;
    }

    private static void assertKind(DomainException.Kind kind, Runnable action) {
        assertEquals(kind, assertThrows(DomainException.class, action::run).getKind());
    }

    private static Reservation confirmedReservation() {
        Reservation reservation = Reservation.create(OWNER, 1L, "Ada", "ada@example.com", 1, AMOUNT, NOW);
        reservation.confirmPayment("charge", AMOUNT, NOW);
        return reservation;
    }

    /** Yalnız adı verilen metodu yanıtlayan, diğer çağrılarda testi düşüren taklit. */
    private static <T> T stub(Class<T> type, String expected, Function<Object[], Object> answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> {
                    assertEquals(expected, method.getName());
                    return answer.apply(arguments);
                }));
    }

    private static final class InMemoryPayments implements PaymentRepository {
        private final List<Payment> rows = new ArrayList<>();
        private final List<UUID> lockedIds = new ArrayList<>();

        @Override
        public Optional<Payment> findById(UUID id) {
            return rows.stream().filter(payment -> payment.getId().equals(id)).findFirst();
        }

        @Override
        public Optional<Payment> findByIdForUpdate(UUID id) {
            lockedIds.add(id);
            return findById(id);
        }

        @Override
        public void save(Payment payment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Payment> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Payment> findByReservationId(UUID reservationId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class InMemoryRefunds implements RefundRepository {
        private final List<Refund> rows = new ArrayList<>();
        private PersistenceException writeFailure;
        private int keyReads;

        @Override
        public void save(Refund refund) {
            if (writeFailure != null) {
                throw writeFailure;
            }
            rows.add(refund);
        }

        @Override
        public Optional<Refund> findByRequestedByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey) {
            keyReads++;
            return rows.stream().filter(refund -> userId.equals(refund.getRequestedByUserId())
                    && idempotencyKey.equals(refund.getIdempotencyKey())).findFirst();
        }

        @Override
        public List<Refund> findByPaymentId(UUID paymentId) {
            return rows.stream().filter(refund -> paymentId.equals(refund.getPaymentId())).toList();
        }

        @Override
        public Optional<Refund> findById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Refund> findByIdForUpdate(UUID id) {
            return rows.stream().filter(refund -> refund.getId().equals(id)).findFirst();
        }
    }
}
