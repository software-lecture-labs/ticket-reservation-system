package com.softwarelecture.ticket.presentation.rest.dto;

import com.softwarelecture.ticket.application.dto.CheckoutResult;
import com.softwarelecture.ticket.application.dto.CheckoutResult.TicketInfo;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckoutResponseTest {
    private static final UUID PAYMENT_ID = new UUID(0, 1);
    private static final UUID TICKET_ID = new UUID(0, 2);
    private static final Instant ISSUED_AT = Instant.parse("2030-01-01T12:00:00Z");
    private static final String CODE = "0123456789abcdef0123456789abcdef";
    private static final TicketInfo TICKET = new TicketInfo(TICKET_ID, CODE, ISSUED_AT);

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void mapsIncompletePaymentStatusesAndSuppressesTicketEvenIfSupplied(PaymentStatus status) {
        CheckoutResponse response = new CheckoutResponse(
                new CheckoutResult(PAYMENT_ID, status, false, Optional.of(TICKET)));

        assertEquals(PAYMENT_ID.toString(), response.paymentId);
        assertEquals(status.name(), response.status);
        assertFalse(response.completed);
        assertNull(response.ticket);
    }

    @Test
    void mapsApprovedCheckoutWithOnlyPublicTicketFields() {
        CheckoutResponse response = new CheckoutResponse(
                new CheckoutResult(PAYMENT_ID, PaymentStatus.APPROVED, false, Optional.of(TICKET)));

        assertEquals("APPROVED", response.status);
        assertTrue(response.completed);
        assertEquals(TICKET_ID.toString(), response.ticket.id);
        assertEquals(CODE, response.ticket.code);
        assertEquals(ISSUED_AT.toString(), response.ticket.issuedAt);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unusableTickets")
    void doesNotCompleteApprovedCheckoutWithoutUsableTicketData(String reason, Optional<TicketInfo> ticket) {
        CheckoutResponse response = new CheckoutResponse(
                new CheckoutResult(PAYMENT_ID, PaymentStatus.APPROVED, false, ticket));

        assertFalse(response.completed);
        assertNull(response.ticket);
    }

    static Stream<Arguments> unusableTickets() {
        return Stream.of(
                Arguments.of("bilet yok", Optional.empty()),
                Arguments.of("bilet alanı boş", null),
                Arguments.of("bilet kimliği yok", Optional.of(new TicketInfo(null, CODE, ISSUED_AT))),
                Arguments.of("kod bilet kodu değil", Optional.of(new TicketInfo(TICKET_ID, "provider-reference", ISSUED_AT))),
                Arguments.of("düzenlenme zamanı yok", Optional.of(new TicketInfo(TICKET_ID, CODE, null))));
    }

    @Test
    void rejectsAMissingResult() {
        assertThrows(IllegalArgumentException.class, () -> new CheckoutResponse(null));
    }

    @Test
    void rejectsAResultWithoutAPaymentId() {
        CheckoutResult result = new CheckoutResult(null, PaymentStatus.PENDING, true, Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> new CheckoutResponse(result));
    }

    @Test
    void rejectsAResultWithoutAStatus() {
        CheckoutResult result = new CheckoutResult(PAYMENT_ID, null, true, Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> new CheckoutResponse(result));
    }

    @Test
    void exposesOnlyCheckoutResponseFields() {
        assertEquals(Set.of("paymentId", "status", "completed", "ticket"), publicFields(CheckoutResponse.class));
    }

    @Test
    void exposesOnlyPublicTicketFields() {
        assertEquals(Set.of("id", "code", "issuedAt"), publicFields(CheckoutResponse.TicketResponse.class));
    }

    private static Set<String> publicFields(Class<?> type) {
        return Arrays.stream(type.getFields()).map(Field::getName).collect(Collectors.toSet());
    }
}
