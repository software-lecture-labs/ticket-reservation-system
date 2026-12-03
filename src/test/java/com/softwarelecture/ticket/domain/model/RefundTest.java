package com.softwarelecture.ticket.domain.model;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefundTest {
    private static final UUID RESERVATION = new UUID(0, 1);
    private static final UUID OWNER = new UUID(0, 2);
    private static final UUID OTHER_USER = new UUID(0, 3);
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(1);
    private static final BigDecimal AMOUNT = new BigDecimal("125.50");
    private static final String KEY = "refund-key";
    private static final String REFERENCE = "refund-reference";

    @Test
    void createsPendingNormalRefundUsingThePaymentAmount() {
        Payment payment = approvedPayment(AMOUNT);
        Refund refund = Refund.request(payment, OWNER, KEY, NOW);

        assertNotNull(refund.getId());
        assertEquals(payment.getId(), refund.getPaymentId());
        assertEquals(OWNER, refund.getRequestedByUserId());
        assertEquals(KEY, refund.getIdempotencyKey());
        assertEquals(Refund.Type.NORMAL, refund.getType());
        assertEquals(AMOUNT, refund.getAmount());
        assertEquals(RefundStatus.PENDING, refund.getStatus());
        assertNull(refund.getProviderReference());
        assertEquals(NOW, refund.getCreatedAt());
        assertEquals(NOW, refund.getUpdatedAt());
    }

    @Test
    void createsSystemCompensationWithoutAUserRequester() {
        Payment payment = compensationRequiredPayment();
        Refund refund = Refund.forCompensation(payment, KEY, NOW);

        assertEquals(payment.getId(), refund.getPaymentId());
        assertEquals(Refund.Type.COMPENSATION, refund.getType());
        assertNull(refund.getRequestedByUserId());
        assertEquals(AMOUNT, refund.getAmount());
        assertEquals(RefundStatus.PENDING, refund.getStatus());
    }

    @Test
    void paymentAwaitingCompensationCannotGetANormalRefund() {
        Payment payment = compensationRequiredPayment();

        assertEquals(DomainException.Kind.CONFLICT,
                assertThrows(DomainException.class, () -> Refund.request(payment, OWNER, KEY, NOW)).getKind());
    }

    @Test
    void approvedPaymentCannotGetACompensation() {
        Payment payment = approvedPayment(AMOUNT);

        assertEquals(DomainException.Kind.CONFLICT,
                assertThrows(DomainException.class, () -> Refund.forCompensation(payment, KEY, NOW)).getKind());
    }

    @Test
    void normalRefundRequiresAnAuthenticatedUser() {
        Payment payment = approvedPayment(AMOUNT);

        assertEquals(DomainException.Kind.UNAUTHENTICATED,
                assertThrows(DomainException.class, () -> Refund.request(payment, null, KEY, NOW)).getKind());
    }

    @Test
    void normalRefundRequiresThePaymentOwner() {
        Payment payment = approvedPayment(AMOUNT);

        assertEquals(DomainException.Kind.FORBIDDEN,
                assertThrows(DomainException.class, () -> Refund.request(payment, OTHER_USER, KEY, NOW)).getKind());
    }

    @Test
    void acceptsAFreeTicketRefund() {
        assertEquals(0, Refund.request(approvedPayment(BigDecimal.ZERO), OWNER, KEY, NOW).getAmount().signum());
    }

    @Test
    void rejectsAMissingPayment() {
        assertEquals(DomainException.Kind.VALIDATION,
                assertThrows(DomainException.class, () -> Refund.request(null, OWNER, KEY, NOW)).getKind());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "  ")
    void rejectsMissingOrBlankKey(String key) {
        Payment payment = approvedPayment(AMOUNT);

        assertThrows(DomainException.class, () -> Refund.request(payment, OWNER, key, NOW));
    }

    @Test
    void rejectsOversizedKey() {
        Payment payment = approvedPayment(AMOUNT);
        String key = "a".repeat(256);

        assertThrows(DomainException.class, () -> Refund.request(payment, OWNER, key, NOW));
    }

    @Test
    void acceptsDefinitiveDeclineFromPending() {
        Refund refund = refund();

        refund.decline(LATER);

        assertEquals(RefundStatus.DECLINED, refund.getStatus());
        assertEquals(LATER, refund.getUpdatedAt());
        assertNull(refund.getProviderReference());
    }

    @Test
    void declinedRefundCannotBeApproved() {
        Refund refund = refund();
        refund.decline(LATER);

        assertThrows(DomainException.class, () -> refund.approveByProvider(REFERENCE, LATER));
    }

    @Test
    void unknownRefundHasNoProviderReference() {
        Refund refund = refund();

        refund.markUnknown(LATER);

        assertEquals(RefundStatus.UNKNOWN, refund.getStatus());
        assertNull(refund.getProviderReference());
    }

    @Test
    void refundCannotBeMarkedUnknownTwice() {
        Refund refund = refund();
        refund.markUnknown(LATER);

        assertThrows(DomainException.class, () -> refund.markUnknown(LATER));
    }

    @Test
    void unknownRefundIsApprovedUnderItsOriginalIdentity() {
        Refund refund = refund();
        UUID operationId = refund.getId();
        refund.markUnknown(LATER);

        refund.approveByProvider(REFERENCE, LATER);

        assertEquals(RefundStatus.PROVIDER_APPROVED, refund.getStatus());
        assertEquals(operationId, refund.getId());
        assertEquals(REFERENCE, refund.getProviderReference());
    }

    @Test
    void unknownRefundCanBeDeclined() {
        Refund refund = refund();
        refund.markUnknown(LATER);

        refund.decline(LATER);

        assertEquals(RefundStatus.DECLINED, refund.getStatus());
    }

    @Test
    void refundCannotBeCompletedBeforeApproval() {
        Refund refund = refund();

        assertThrows(DomainException.class, () -> refund.complete(NOW));
    }

    @Test
    void approvedRefundCannotBeApprovedAgain() {
        Refund refund = refund();
        refund.approveByProvider(REFERENCE, NOW);

        assertThrows(DomainException.class, () -> refund.approveByProvider("another-reference", NOW));
    }

    @Test
    void completionPreservesTheProviderReference() {
        Refund refund = refund();
        refund.approveByProvider(REFERENCE, NOW);

        refund.complete(LATER);

        assertEquals(RefundStatus.COMPLETED, refund.getStatus());
        assertEquals(REFERENCE, refund.getProviderReference());
        assertEquals(LATER, refund.getUpdatedAt());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("transitionsAfterCompletion")
    void completedRefundIsTerminal(String reason, Consumer<Refund> action) {
        Refund refund = refund();
        refund.approveByProvider(REFERENCE, NOW);
        refund.complete(LATER);

        assertThrows(DomainException.class, () -> action.accept(refund));
        assertEquals(RefundStatus.COMPLETED, refund.getStatus());
        assertEquals(REFERENCE, refund.getProviderReference());
    }

    static Stream<Arguments> transitionsAfterCompletion() {
        return Stream.of(
                Arguments.of("yeniden tamamlama", action(refund -> refund.complete(LATER))),
                Arguments.of("ret", action(refund -> refund.decline(LATER))),
                Arguments.of("belirsiz", action(refund -> refund.markUnknown(LATER))),
                Arguments.of("yeniden onay", action(refund -> refund.approveByProvider("another-reference", LATER))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidApprovals")
    void rejectsInvalidProviderReferenceAndBackdatedUpdate(String reason, Consumer<Refund> action) {
        Refund refund = refund();

        assertThrows(DomainException.class, () -> action.accept(refund));
        assertEquals(RefundStatus.PENDING, refund.getStatus());
        assertEquals(NOW, refund.getUpdatedAt());
        assertNull(refund.getProviderReference());
    }

    static Stream<Arguments> invalidApprovals() {
        return Stream.of(
                Arguments.of("referans boş", action(refund -> refund.approveByProvider(" ", LATER))),
                Arguments.of("zaman geriye dönük",
                        action(refund -> refund.approveByProvider(REFERENCE, NOW.minusSeconds(1)))));
    }

    private static Consumer<Refund> action(Consumer<Refund> action) {
        return action;
    }

    private static Refund refund() {
        return Refund.request(approvedPayment(AMOUNT), OWNER, KEY, NOW);
    }

    private static Payment compensationRequiredPayment() {
        Payment payment = payment(AMOUNT);
        payment.requireCompensation("original-charge", NOW);
        return payment;
    }

    private static Payment approvedPayment(BigDecimal amount) {
        Payment payment = payment(amount);
        payment.approve("original-charge", NOW);
        return payment;
    }

    private static Payment payment(BigDecimal amount) {
        return Payment.create(RESERVATION, OWNER, "payment-key", amount, NOW);
    }
}
