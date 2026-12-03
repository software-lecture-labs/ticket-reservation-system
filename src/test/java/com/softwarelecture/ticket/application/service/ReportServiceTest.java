
package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.ReportResult;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.repository.ReportRepository;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportServiceTest {

    private static final Instant FROM =
            Instant.parse("2030-01-01T00:00:00Z");

    private static final Instant TO =
            Instant.parse("2030-02-01T00:00:00Z");

    private final List<Event> events = new ArrayList<>();

    private final Map<ReservationStatus, Long> counts =
            new EnumMap<>(ReservationStatus.class);

    private BigDecimal grossRevenue = BigDecimal.ZERO;
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    private final ReportRepository repository = ReportRepository.class.cast(
            Proxy.newProxyInstance(
                    ReportRepository.class.getClassLoader(),
                    new Class<?>[] {ReportRepository.class},
                    (proxy, method, arguments) -> {
                        assertEquals(FROM, arguments[0]);
                        assertEquals(TO, arguments[1]);

                        return switch (method.getName()) {
                            case "findEvents" -> List.copyOf(events);
                            case "countReservations" -> counts.values()
                                    .stream()
                                    .mapToLong(Long::longValue)
                                    .sum();
                            case "countReservationsByStatus" ->
                                    counts.getOrDefault(arguments[2], 0L);
                            case "sumCollectedPayments" -> grossRevenue;
                            case "sumCompletedRefunds" -> refundedAmount;
                            default -> throw new UnsupportedOperationException(
                                    method.getName());
                        };
                    }));

    private final ReportService service = new ReportService(repository);

    @Test
    void calculatesEventOccupancy() {
        Event event = event(100);
        event.reserve(10, FROM);
        event.reserve(10, FROM);
        event.reserve(10, FROM);
        event.reserve(10, FROM);
        event.reserve(10, FROM);
        event.reserve(10, FROM);
        event.reserve(5, FROM);
        events.add(event);

        ReportResult result = service.generate(FROM, TO);
        ReportResult.EventOccupancy occupancy = result.events().getFirst();

        assertEquals(100, occupancy.capacity());
        assertEquals(65, occupancy.occupiedSeats());
        assertEquals(35, occupancy.availableSeats());
        assertEquals(new BigDecimal("65.00"), occupancy.occupancyRate());
    }

    @Test
    void roundsOccupancyToTwoDecimalPlaces() {
        Event event = event(3);
        event.reserve(1, FROM);
        events.add(event);

        ReportResult result = service.generate(FROM, TO);

        assertEquals(new BigDecimal("33.33"),
                result.events().getFirst().occupancyRate());
    }

    @Test
    void countsReservationsByStatus() {
        counts.put(ReservationStatus.ACTIVE, 4L);
        counts.put(ReservationStatus.CONFIRMED, 10L);
        counts.put(ReservationStatus.CANCELLED, 3L);
        counts.put(ReservationStatus.EXPIRED, 2L);
        counts.put(ReservationStatus.REFUND_PENDING, 1L);
        counts.put(ReservationStatus.REFUNDED, 2L);

        ReportResult.ReservationSummary summary =
                service.generate(FROM, TO).reservations();

        assertEquals(22, summary.total());
        assertEquals(4, summary.active());
        assertEquals(10, summary.confirmed());
        assertEquals(3, summary.cancelled());
        assertEquals(2, summary.expired());
        assertEquals(1, summary.refundPending());
        assertEquals(2, summary.refunded());
    }

    @Test
    void calculatesNetRevenueAfterRefunds() {
        grossRevenue = new BigDecimal("1500.50");
        refundedAmount = new BigDecimal("250.25");

        ReportResult.RevenueSummary revenue =
                service.generate(FROM, TO).revenue();

        assertEquals(new BigDecimal("1500.50"), revenue.grossRevenue());
        assertEquals(new BigDecimal("250.25"), revenue.refundedAmount());
        assertEquals(new BigDecimal("1250.25"), revenue.netRevenue());
        assertEquals("TRY", revenue.currency());
    }

    @Test
    void allowsNegativeNetRevenue() {
        grossRevenue = new BigDecimal("100.00");
        refundedAmount = new BigDecimal("250.00");

        ReportResult.RevenueSummary revenue =
                service.generate(FROM, TO).revenue();

        assertEquals(new BigDecimal("-150.00"), revenue.netRevenue());
    }

    @Test
    void emptyReportReturnsZeroValues() {
        ReportResult result = service.generate(FROM, TO);

        assertEquals(FROM, result.from());
        assertEquals(TO, result.to());
        assertTrue(result.events().isEmpty());
        assertEquals(0, result.reservations().total());
        assertEquals(new BigDecimal("0.00"), result.revenue().grossRevenue());
        assertEquals(new BigDecimal("0.00"), result.revenue().refundedAmount());
        assertEquals(new BigDecimal("0.00"), result.revenue().netRevenue());
    }

    @Test
    void rejectsReversedDateRange() {
        assertInvalidRange(TO, FROM);
    }

    @Test
    void rejectsEqualDates() {
        assertInvalidRange(FROM, FROM);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingDates")
    void rejectsMissingDates(String reason, Instant from, Instant to) {
        assertInvalidRange(from, to);
    }

    static Stream<Arguments> missingDates() {
        return Stream.of(
                Arguments.of("başlangıç yok", null, TO),
                Arguments.of("bitiş yok", FROM, null),
                Arguments.of("ikisi de yok", null, null));
    }

    private void assertInvalidRange(Instant from, Instant to) {
        DomainException exception = assertThrows(
                DomainException.class,
                () -> service.generate(from, to));

        assertEquals(DomainException.Kind.VALIDATION, exception.getKind());
    }

    private Event event(int capacity) {
        return Event.create(
                "Test Konseri",
                "Test Sahnesi",
                FROM.plusSeconds(3600),
                capacity,
                new BigDecimal("125.50"));
    }
}
