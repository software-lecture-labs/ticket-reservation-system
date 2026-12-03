package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import jakarta.faces.application.FacesMessage;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
    @MethodSource("unsettledChargesForEveryReservationState")
    void unsettledChargeNeverOffersAnotherPayment(PaymentStatus payment, ReservationStatus status) {
        assertEquals(PaymentView.Screen.WAITING, PaymentView.screenFor(status, payment, false));
    }

    static Stream<Arguments> unsettledChargesForEveryReservationState() {
        return Stream.of(PaymentStatus.PENDING, PaymentStatus.UNKNOWN)
                .flatMap(payment -> Arrays.stream(ReservationStatus.values())
                        .map(status -> Arguments.of(payment, status)));
    }

    @ParameterizedTest
    @EnumSource(ReservationStatus.class)
    void chargeAwaitingCompensationNeverShowsATicket(ReservationStatus status) {
        assertEquals(PaymentView.Screen.COMPENSATION,
                PaymentView.screenFor(status, PaymentStatus.COMPENSATION_REQUIRED, true));
    }

    @Test
    void confirmedReservationWithAValidTicketShowsTheTicket() {
        assertEquals(PaymentView.Screen.TICKET,
                PaymentView.screenFor(ReservationStatus.CONFIRMED, PaymentStatus.APPROVED, true));
    }

    @Test
    void confirmedReservationWithoutAValidTicketIsClosed() {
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

        assertEquals(PaymentView.paymentKey(reservation, PaymentView.parseAttempt("0", 0)),
                PaymentView.paymentKey(reservation, PaymentView.parseAttempt("0", 1)));
    }

    @Test
    void newAttemptAfterADeclineGetsANewKey() {
        UUID reservation = UUID.randomUUID();

        assertNotEquals(PaymentView.paymentKey(reservation, PaymentView.parseAttempt("0", 0)),
                PaymentView.paymentKey(reservation, PaymentView.parseAttempt("1", 1)));
    }

    @Test
    void differentReservationsNeverShareAKey() {
        assertNotEquals(PaymentView.paymentKey(UUID.randomUUID(), 0), PaymentView.paymentKey(UUID.randomUUID(), 0));
    }

    @Test
    void paymentKeyFitsTheStoredColumn() {
        assertTrue(PaymentView.paymentKey(UUID.randomUUID(), 0).length() <= 255);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "-1", "abc", "2", "1000000000000"})
    void attemptNumbersThatWereNeverIssuedAreRejected(String value) {
        assertThrows(DomainException.class, () -> PaymentView.parseAttempt(value, 1));
    }

    @Test
    void ticketShowsTheDayInTurkeyTime() {
        assertEquals("23 Aralık 2026 Çarşamba", PaymentView.formatDay(Instant.parse("2026-12-22T22:30:00Z")));
    }

    @Test
    void ticketShowsTheClockInTurkeyTime() {
        assertEquals("01:30", PaymentView.formatClock(Instant.parse("2026-12-22T22:30:00Z")));
    }

    @Test
    void ticketCodeIsSplitWithoutChangingAnyCharacter() {
        String code = "e458f10452c58ac44f006048f930f8e8";
        List<String> groups = PaymentView.codeGroups(code);

        assertEquals(8, groups.size());
        assertEquals(code, String.join("", groups));
    }

    @Test
    void lastCodeGroupMayBeShorter() {
        assertEquals(List.of("abcd", "e"), PaymentView.codeGroups("abcde"));
    }

    @Test
    void emptyCodeHasNoGroups() {
        assertEquals(List.of(), PaymentView.codeGroups(""));
    }

    @Test
    void approvedPaymentWithATicketIsAnnounced() {
        assertEquals("Ödemen onaylandı.", PaymentView.notice(PaymentStatus.APPROVED, true, false).text());
    }

    @Test
    void approvedFreeReservationIsAnnouncedAsAConfirmedTicket() {
        assertEquals("Biletin onaylandı.", PaymentView.notice(PaymentStatus.APPROVED, true, true).text());
    }

    @Test
    void approvalWithoutATicketIsNotAnnounced() {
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
    void compensationThatHasNotStartedIsExplained() {
        assertEquals("Telafi iadesi henüz başlatılamadı.", PaymentView.compensationText(null));
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = RefundStatus.class, names = "PROVIDER_APPROVED")
    void compensationCanBeRetriedWhenARepeatCanHelp(RefundStatus status) {
        assertTrue(PaymentView.isCompensationRetryable(status));
    }

    @ParameterizedTest
    @EnumSource(value = RefundStatus.class, names = {"COMPLETED", "DECLINED", "UNKNOWN"})
    void compensationIsNotRetriedWhenARepeatCannotHelp(RefundStatus status) {
        assertFalse(PaymentView.isCompensationRetryable(status));
    }
}
