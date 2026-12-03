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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentTest {
    private static final UUID RESERVATION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String KEY = "checkout-1";
    private static final BigDecimal AMOUNT = new BigDecimal("125.50");
    private static final Instant CREATED = Instant.parse("2030-01-01T12:00:00Z");
    private static final Instant UPDATED = CREATED.plusSeconds(1);

    @Test
    void createsPendingPaymentInTry() {
        Payment payment = payment();

        assertNotNull(payment.getId());
        assertEquals(RESERVATION_ID, payment.getReservationId());
        assertEquals(USER_ID, payment.getUserId());
        assertEquals(KEY, payment.getIdempotencyKey());
        assertEquals(AMOUNT, payment.getAmount());
        assertEquals("TRY", payment.getCurrency());
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertNull(payment.getProviderReference());
        assertEquals(CREATED, payment.getCreatedAt());
        assertEquals(CREATED, payment.getUpdatedAt());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPayments")
    void rejectsMissingFieldsAndInvalidAmounts(String reason, UUID reservation, UUID user, String key,
            BigDecimal amount, Instant created) {
        assertThrows(DomainException.class, () -> Payment.create(reservation, user, key, amount, created));
    }

    static Stream<Arguments> invalidPayments() {
        return Stream.of(
                Arguments.of("rezervasyon yok", null, USER_ID, KEY, AMOUNT, CREATED),
                Arguments.of("kullanıcı yok", RESERVATION_ID, null, KEY, AMOUNT, CREATED),
                Arguments.of("anahtar yok", RESERVATION_ID, USER_ID, null, AMOUNT, CREATED),
                Arguments.of("anahtar boş", RESERVATION_ID, USER_ID, " ", AMOUNT, CREATED),
                Arguments.of("tutar yok", RESERVATION_ID, USER_ID, KEY, null, CREATED),
                Arguments.of("tutar negatif", RESERVATION_ID, USER_ID, KEY, AMOUNT.negate(), CREATED),
                Arguments.of("oluşturma zamanı yok", RESERVATION_ID, USER_ID, KEY, AMOUNT, null));
    }

    @Test
    void zeroAmountIsAllowed() {
        assertEquals(BigDecimal.ZERO, Payment.create(RESERVATION_ID, USER_ID, KEY, BigDecimal.ZERO, CREATED).getAmount());
    }

    @Test
    void approvesPendingPaymentAndPreservesCreationTime() {
        Payment payment = payment();

        payment.approve("charge-1", UPDATED);

        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
        assertEquals("charge-1", payment.getProviderReference());
        assertEquals(CREATED, payment.getCreatedAt());
        assertEquals(UPDATED, payment.getUpdatedAt());
    }

    @Test
    void approvedPaymentCannotBeDeclined() {
        Payment payment = payment();
        payment.approve("charge-1", UPDATED);

        assertThrows(DomainException.class, () -> payment.decline(UPDATED));
    }

    @Test
    void unknownPaymentHasNoProviderReference() {
        Payment payment = payment();

        payment.markUnknown(UPDATED);

        assertEquals(PaymentStatus.UNKNOWN, payment.getStatus());
        assertNull(payment.getProviderReference());
    }

    @Test
    void paymentCannotBeMarkedUnknownTwice() {
        Payment payment = unknownPayment();

        assertThrows(DomainException.class, () -> payment.markUnknown(UPDATED));
    }

    @Test
    void unknownPaymentCanBeResolvedAsApproved() {
        Payment payment = unknownPayment();

        payment.approve("charge-1", UPDATED);

        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
    }

    @Test
    void unknownPaymentCanBeResolvedAsDeclined() {
        Payment payment = unknownPayment();

        payment.decline(UPDATED);

        assertEquals(PaymentStatus.DECLINED, payment.getStatus());
        assertNull(payment.getProviderReference());
    }

    @Test
    void declinedPaymentCannotBeApproved() {
        Payment payment = unknownPayment();
        payment.decline(UPDATED);

        assertThrows(DomainException.class, () -> payment.approve("charge-2", UPDATED));
    }

    @Test
    void unknownPaymentCanRequireCompensation() {
        Payment payment = unknownPayment();

        payment.requireCompensation("charge-3", UPDATED);

        assertEquals(PaymentStatus.COMPENSATION_REQUIRED, payment.getStatus());
        assertEquals("charge-3", payment.getProviderReference());
    }

    @Test
    void paymentRequiringCompensationCannotBeApproved() {
        Payment payment = unknownPayment();
        payment.requireCompensation("charge-3", UPDATED);

        assertThrows(DomainException.class, () -> payment.approve("charge-3", UPDATED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTransitions")
    void rejectsMissingReferenceOrInvalidTimestampWithoutChangingState(String reason, Consumer<Payment> action) {
        Payment payment = payment();

        assertThrows(DomainException.class, () -> action.accept(payment));
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertEquals(CREATED, payment.getUpdatedAt());
        assertNull(payment.getProviderReference());
    }

    static Stream<Arguments> invalidTransitions() {
        return Stream.of(
                Arguments.of("onayda referans yok", action(payment -> payment.approve(null, UPDATED))),
                Arguments.of("telafide referans boş", action(payment -> payment.requireCompensation(" ", UPDATED))),
                Arguments.of("retta zaman yok", action(payment -> payment.decline(null))),
                Arguments.of("onay zamanı geriye dönük",
                        action(payment -> payment.approve("charge-1", CREATED.minusSeconds(1)))));
    }

    private static Consumer<Payment> action(Consumer<Payment> action) {
        return action;
    }

    private static Payment unknownPayment() {
        Payment payment = payment();
        payment.markUnknown(UPDATED);
        return payment;
    }

    private static Payment payment() {
        return Payment.create(RESERVATION_ID, USER_ID, KEY, AMOUNT, CREATED);
    }
}
