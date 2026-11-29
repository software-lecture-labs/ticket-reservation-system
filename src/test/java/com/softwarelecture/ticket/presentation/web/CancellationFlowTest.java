package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.application.dto.RefundResult;
import com.softwarelecture.ticket.application.service.PaymentOverviewService;
import com.softwarelecture.ticket.application.service.RefundService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import jakarta.faces.application.FacesMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CancellationFlowTest {
    private final UUID owner = UUID.randomUUID();
    private final UUID reservationId = UUID.randomUUID();
    private final UUID paymentId = UUID.randomUUID();
    private final List<String> refundKeys = new ArrayList<>();

    private ReservationStatus statusAfterCancel = ReservationStatus.REFUND_PENDING;
    private UUID recordedPayment = paymentId;
    private long declinedRefunds;
    private DomainException refundFailure;

    @Test
    void cancellingAnUnpaidReservationAsksForNoRefund() {
        statusAfterCancel = ReservationStatus.CANCELLED;

        CancellationFlow.Outcome outcome = flow().cancel(owner, reservationId);

        assertTrue(refundKeys.isEmpty());
        assertEquals(ReservationStatus.CANCELLED, outcome.reservation().getStatus());
        assertEquals(FacesMessage.SEVERITY_INFO, outcome.notice().severity());
    }

    @Test
    void cancellingAPaidReservationRequestsItsRefundAndReturnsTheFreshState() {
        CancellationFlow.Outcome outcome = flow().cancel(owner, reservationId);

        assertEquals(List.of(CancellationFlow.refundKey(paymentId, 0)), refundKeys);
        assertEquals(ReservationStatus.REFUNDED, outcome.reservation().getStatus());
        assertEquals(CancellationFlow.notice(RefundStatus.COMPLETED), outcome.notice());
    }

    @Test
    void aFailedRefundIsNotReportedAsAFailedCancellation() {
        refundFailure = new DomainException(DomainException.Kind.CONFLICT, "Başka bir iade var.");

        CancellationFlow.Outcome outcome = flow().cancel(owner, reservationId);

        assertEquals(FacesMessage.SEVERITY_WARN, outcome.notice().severity());
        assertTrue(outcome.notice().text().startsWith("Rezervasyon iptal edildi ancak iade başlatılamadı"));
    }

    @Test
    void aNewRefundKeyIsUsedOnlyAfterADefinitiveDecline() {
        flow().refund(owner, reservationId);
        flow().refund(owner, reservationId);
        declinedRefunds = 1;
        flow().refund(owner, reservationId);

        assertEquals(refundKeys.get(0), refundKeys.get(1));
        assertEquals(CancellationFlow.refundKey(paymentId, 1), refundKeys.get(2));
        assertTrue(refundKeys.get(2).length() <= 255);
    }

    @Test
    void nothingIsRefundedWithoutARecordedPayment() {
        recordedPayment = null;
        CancellationFlow flow = flow();

        assertThrows(DomainException.class, () -> flow.refund(owner, reservationId));
        assertTrue(refundKeys.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = RefundStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
    void unfinishedRefundsAreNeverReportedAsSuccess(RefundStatus status) {
        assertNotNull(CancellationFlow.notice(status).text());
        assertTrue(CancellationFlow.notice(status).severity() != FacesMessage.SEVERITY_INFO);
    }

    @Test
    void retryIsOfferedOnlyWhenARepeatCanChangeTheResult() {
        assertEquals("İadeyi başlat", CancellationFlow.retryLabel(null));
        assertEquals("İadeyi tekrar dene", CancellationFlow.retryLabel(RefundStatus.DECLINED));
        assertEquals("İadeyi tamamla", CancellationFlow.retryLabel(RefundStatus.PROVIDER_APPROVED));
        assertNull(CancellationFlow.retryLabel(RefundStatus.PENDING));
        assertNull(CancellationFlow.retryLabel(RefundStatus.UNKNOWN));
        assertNull(CancellationFlow.retryLabel(RefundStatus.COMPLETED));
    }

    private CancellationFlow flow() {
        ReservationService reservations = new ReservationService() {
            @Override
            public Reservation cancel(UUID userId, UUID id) {
                return reservation(statusAfterCancel);
            }

            @Override
            public Reservation find(UUID userId, UUID id) {
                return reservation(refundFailure == null ? ReservationStatus.REFUNDED
                        : ReservationStatus.REFUND_PENDING);
            }
        };
        PaymentOverviewService overviews = new PaymentOverviewService() {
            @Override
            public PaymentOverview find(UUID userId, UUID id) {
                return new PaymentOverview(recordedPayment, PaymentStatus.APPROVED, null, null, 0, declinedRefunds);
            }
        };
        RefundService refunds = new RefundService() {
            @Override
            public RefundResult refund(UUID userId, UUID payment, String idempotencyKey) {
                if (refundFailure != null) {
                    throw refundFailure;
                }
                refundKeys.add(idempotencyKey);
                return new RefundResult(UUID.randomUUID(), RefundStatus.COMPLETED, true, Optional.empty());
            }
        };
        return new CancellationFlow(reservations, overviews, refunds);
    }

    private static Reservation reservation(ReservationStatus status) {
        return new Reservation() {
            @Override
            public ReservationStatus getStatus() { return status; }
        };
    }
}
