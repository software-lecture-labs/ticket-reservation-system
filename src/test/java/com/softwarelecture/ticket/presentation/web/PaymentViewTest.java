package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import jakarta.faces.application.FacesMessage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentViewTest {
    @ParameterizedTest
    @NullSource
    @EnumSource(value = PaymentStatus.class, names = "DECLINED")
    void activeReservationCanBePaidBeforeAnyAttemptOrAfterADecline(PaymentStatus payment) {
        assertEquals(PaymentView.Screen.PAY, PaymentView.screenFor(ReservationStatus.ACTIVE, payment, false));
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"PENDING", "UNKNOWN"})
    void unsettledChargeNeverOffersAnotherPayment(PaymentStatus payment) {
        for (ReservationStatus status : ReservationStatus.values()) {
            assertEquals(PaymentView.Screen.WAITING, PaymentView.screenFor(status, payment, false));
        }
    }

    @ParameterizedTest
    @EnumSource(ReservationStatus.class)
    void chargeAwaitingCompensationNeverShowsATicket(ReservationStatus status) {
        assertEquals(PaymentView.Screen.COMPENSATION,
                PaymentView.screenFor(status, PaymentStatus.COMPENSATION_REQUIRED, true));
    }

    @Test
    void ticketIsShownOnlyForAConfirmedReservationWithAValidTicket() {
        assertEquals(PaymentView.Screen.TICKET,
                PaymentView.screenFor(ReservationStatus.CONFIRMED, PaymentStatus.APPROVED, true));
        assertEquals(PaymentView.Screen.CLOSED,
                PaymentView.screenFor(ReservationStatus.CONFIRMED, PaymentStatus.APPROVED, false));
    }

    @ParameterizedTest
    @EnumSource(value = ReservationStatus.class, names = {"CANCELLED", "EXPIRED", "REFUND_PENDING", "REFUNDED"})
    void closedReservationsCannotBePaid(ReservationStatus status) {
        assertEquals(PaymentView.Screen.CLOSED, PaymentView.screenFor(status, null, false));
    }

    @Test
    void resubmittingTheSameFormKeepsTheSameKey() {
        UUID reservation = UUID.randomUUID();
        String first = PaymentView.paymentKey(reservation, PaymentView.parseAttempt("0", 0));

        assertEquals(first, PaymentView.paymentKey(reservation, PaymentView.parseAttempt("0", 1)));
        assertNotEquals(first, PaymentView.paymentKey(reservation, PaymentView.parseAttempt("1", 1)));
        assertNotEquals(first, PaymentView.paymentKey(UUID.randomUUID(), 0));
        assertTrue(first.length() <= 255);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "-1", "abc", "2", "1000000000000"})
    void attemptNumbersThatWereNeverIssuedAreRejected(String value) {
        assertThrows(DomainException.class, () -> PaymentView.parseAttempt(value, 1));
    }

    @Test
    void ticketShowsDayAndClockInTurkeyTime() {
        Instant startsAt = Instant.parse("2026-12-22T22:30:00Z");

        assertEquals("23 Aralık 2026 Çarşamba", PaymentView.formatDay(startsAt));
        assertEquals("01:30", PaymentView.formatClock(startsAt));
    }

    @Test
    void ticketCodeIsSplitWithoutChangingAnyCharacter() {
        String code = "e458f10452c58ac44f006048f930f8e8";
        List<String> groups = PaymentView.codeGroups(code);

        assertEquals(8, groups.size());
        assertEquals(code, String.join("", groups));
        assertEquals(List.of("abcd", "e"), PaymentView.codeGroups("abcde"));
        assertEquals(List.of(), PaymentView.codeGroups(""));
    }

    @Test
    void approvalIsAnnouncedOnlyTogetherWithATicket() {
        assertEquals("Ödemen onaylandı.", PaymentView.notice(PaymentStatus.APPROVED, true, false).text());
        assertEquals("Biletin onaylandı.", PaymentView.notice(PaymentStatus.APPROVED, true, true).text());
        assertNull(PaymentView.notice(PaymentStatus.APPROVED, false, false));
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void unapprovedResultsAreNeverReportedAsSuccess(PaymentStatus status) {
        PaymentView.Notice notice = PaymentView.notice(status, false, false);

        assertNotNull(notice);
        assertNotEquals(FacesMessage.SEVERITY_INFO, notice.severity());
    }

    @ParameterizedTest
    @EnumSource(RefundStatus.class)
    void everyRefundStateHasAnExplanation(RefundStatus status) {
        assertFalse(PaymentView.compensationText(status).isBlank());
    }

    @Test
    void compensationCanBeRetriedOnlyWhenARepeatCanHelp() {
        assertTrue(PaymentView.isCompensationRetryable(null));
        assertTrue(PaymentView.isCompensationRetryable(RefundStatus.PROVIDER_APPROVED));
        assertFalse(PaymentView.isCompensationRetryable(RefundStatus.COMPLETED));
        assertFalse(PaymentView.isCompensationRetryable(RefundStatus.DECLINED));
        assertFalse(PaymentView.isCompensationRetryable(RefundStatus.UNKNOWN));
        assertEquals("Telafi iadesi henüz başlatılamadı.", PaymentView.compensationText(null));
    }
}
