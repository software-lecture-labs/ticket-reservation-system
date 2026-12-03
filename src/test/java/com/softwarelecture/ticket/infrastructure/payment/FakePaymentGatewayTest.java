package com.softwarelecture.ticket.infrastructure.payment;

import com.softwarelecture.ticket.domain.port.PaymentGateway;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Outcome;
import com.softwarelecture.ticket.domain.port.PaymentGateway.Result;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FakePaymentGatewayTest {
    private static final UUID CHARGE_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID REFUND_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final BigDecimal AMOUNT = new BigDecimal("125.50");
    private static final String PAYMENT_REFERENCE = "fake-charge-" + CHARGE_ID;

    @Test
    void approvesChargeWithStableReference() {
        PaymentGateway gateway = new FakePaymentGateway();
        Result expected = new Result(Outcome.APPROVED, PAYMENT_REFERENCE);

        assertEquals(expected, gateway.charge(CHARGE_ID, AMOUNT));
        assertEquals(expected, gateway.charge(CHARGE_ID, AMOUNT));
    }

    @Test
    void approvesRefundWithStableRefundReference() {
        PaymentGateway gateway = new FakePaymentGateway();
        Result expected = new Result(Outcome.APPROVED, "fake-refund-" + REFUND_ID);

        assertEquals(expected, gateway.refund(REFUND_ID, PAYMENT_REFERENCE, AMOUNT));
        assertEquals(expected, gateway.refund(REFUND_ID, PAYMENT_REFERENCE, AMOUNT));
    }

    @ParameterizedTest(name = "ödeme {0}, iade {1}")
    @CsvSource({"DECLINED, UNAVAILABLE", "UNAVAILABLE, DECLINED"})
    void simulatesTheConfiguredChargeOutcome(Outcome charge, Outcome refund) {
        PaymentGateway gateway = new FakePaymentGateway(charge, refund);

        assertEquals(new Result(charge, null), gateway.charge(CHARGE_ID, AMOUNT));
    }

    @ParameterizedTest(name = "ödeme {0}, iade {1}")
    @CsvSource({"DECLINED, UNAVAILABLE", "UNAVAILABLE, DECLINED"})
    void simulatesTheRefundOutcomeIndependentlyOfTheCharge(Outcome charge, Outcome refund) {
        PaymentGateway gateway = new FakePaymentGateway(charge, refund);

        assertEquals(new Result(refund, null), gateway.refund(REFUND_ID, PAYMENT_REFERENCE, AMOUNT));
    }

    @Test
    void chargeRequiresAnOperationId() {
        PaymentGateway gateway = new FakePaymentGateway();

        assertThrows(IllegalArgumentException.class, () -> gateway.charge(null, AMOUNT));
    }

    @Test
    void chargeRequiresAnAmount() {
        PaymentGateway gateway = new FakePaymentGateway();

        assertThrows(IllegalArgumentException.class, () -> gateway.charge(CHARGE_ID, null));
    }

    @Test
    void chargeRejectsANegativeAmount() {
        PaymentGateway gateway = new FakePaymentGateway();
        BigDecimal negative = AMOUNT.negate();

        assertThrows(IllegalArgumentException.class, () -> gateway.charge(CHARGE_ID, negative));
    }

    @Test
    void refundRequiresThePaymentReference() {
        PaymentGateway gateway = new FakePaymentGateway();

        assertThrows(IllegalArgumentException.class, () -> gateway.refund(REFUND_ID, " ", AMOUNT));
    }

    @Test
    void approvedResultRequiresAProviderReference() {
        assertThrows(IllegalArgumentException.class, () -> new Result(Outcome.APPROVED, null));
    }

    @Test
    void unapprovedResultCannotCarryAProviderReference() {
        assertThrows(IllegalArgumentException.class, () -> new Result(Outcome.DECLINED, PAYMENT_REFERENCE));
    }
}
