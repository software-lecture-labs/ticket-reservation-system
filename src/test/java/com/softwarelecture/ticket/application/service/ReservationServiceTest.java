package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.CreateReservation;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.EventCriteria;
import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.repository.EventRepository;
import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import com.softwarelecture.ticket.domain.repository.SeatRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ReservationServiceTest {
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private final UUID owner = UUID.randomUUID();
    private MemoryEvents events;
    private MemoryReservations reservations;
    private ReservationService service;
    private MemorySeats seats;
    private MutableClock clock;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        Event event = Event.create("Konser", "Sahne", NOW.plusSeconds(3600), 5, new BigDecimal("150.00"));
        // Simulate the identity normally assigned when JPA loads a persisted event.
        Field identity = Event.class.getDeclaredField("id");
        identity.setAccessible(true);
        identity.set(event, 1L);
        events = new MemoryEvents(event);
        reservations = new MemoryReservations();
        seats = new MemorySeats();
        clock = new MutableClock();
        service = new ReservationService(events, reservations, seats, clock);
    }

    private CreateReservation command(int quantity) {
        return new CreateReservation(1L, "Ada", "ada@example.com", quantity);
    }

    @Test
    void createUsesTheServerPrice() {
        assertEquals(new BigDecimal("300.00"), service.create(owner, command(2)).getTotalPrice());
    }

    @Test
    void createTakesSeatsFromTheInventory() {
        service.create(owner, command(2));

        assertEquals(3, events.event.getAvailableSeats());
    }

    @Test
    void ownerCanFindTheCreatedReservation() {
        Reservation result = service.create(owner, command(2));

        assertEquals(result, service.find(owner, result.getId()));
    }

    @Test
    void invalidQuantityDoesNotChangeInventoryOrSave() {
        assertThrows(DomainException.class, () -> service.create(owner, command(0)));
        assertEquals(5, events.event.getAvailableSeats());
        assertTrue(reservations.values.isEmpty());
    }

    @Test
    void missingEventDoesNotCreateReservation() {
        events.event = null;

        DomainException error = assertThrows(DomainException.class, () -> service.create(owner, command(1)));

        assertEquals(DomainException.Kind.NOT_FOUND, error.getKind());
        assertTrue(reservations.values.isEmpty());
    }

    @Test
    void cancellationReturnsTheSeats() {
        Reservation reservation = service.create(owner, command(2));

        service.cancel(owner, reservation.getId());

        assertEquals(ReservationStatus.CANCELLED, reservation.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void secondCancellationIsRejectedWithoutReturningSeatsAgain() {
        Reservation reservation = service.create(owner, command(2));
        service.cancel(owner, reservation.getId());

        assertThrows(DomainException.class, () -> service.cancel(owner, reservation.getId()));
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void missingReservationReturnsNotFound() {
        UUID id = UUID.randomUUID();

        assertEquals(DomainException.Kind.NOT_FOUND,
                assertThrows(DomainException.class, () -> service.find(owner, id)).getKind());
    }

    @Test
    void nullCommandIsRejected() {
        assertThrows(DomainException.class, () -> service.create(owner, null));
        assertTrue(reservations.values.isEmpty());
    }

    @Test
    void missingEventIdIsRejected() {
        CreateReservation command = new CreateReservation(null, "Ada", "ada@example.com", 1);

        assertThrows(DomainException.class, () -> service.create(owner, command));
        assertTrue(reservations.values.isEmpty());
    }

    @Test
    void reservationBelongsToItsCreator() {
        assertEquals(owner, service.create(owner, command(2)).getUserId());
    }

    @Test
    void strangerCannotReadAReservation() {
        Reservation result = service.create(owner, command(2));
        UUID stranger = UUID.randomUUID();

        assertEquals(DomainException.Kind.FORBIDDEN,
                assertThrows(DomainException.class, () -> service.find(stranger, result.getId())).getKind());
    }

    @Test
    void strangerCannotCancelAReservation() {
        Reservation result = service.create(owner, command(2));
        UUID stranger = UUID.randomUUID();

        assertEquals(DomainException.Kind.FORBIDDEN,
                assertThrows(DomainException.class, () -> service.cancel(stranger, result.getId())).getKind());
        assertEquals(ReservationStatus.ACTIVE, result.getStatus());
        assertEquals(3, events.event.getAvailableSeats());
    }

    @Test
    void legacyReservationCannotBeReadEvenWithMatchingContactEmail() throws ReflectiveOperationException {
        Reservation legacy = legacyReservation();

        assertEquals(DomainException.Kind.FORBIDDEN,
                assertThrows(DomainException.class, () -> service.find(owner, legacy.getId())).getKind());
    }

    @Test
    void legacyReservationCannotBeCancelledEvenWithMatchingContactEmail() throws ReflectiveOperationException {
        Reservation legacy = legacyReservation();

        assertEquals(DomainException.Kind.FORBIDDEN,
                assertThrows(DomainException.class, () -> service.cancel(owner, legacy.getId())).getKind());
        assertEquals(ReservationStatus.ACTIVE, legacy.getStatus());
    }

    @Test
    void anonymousCallerCannotCreate() {
        assertEquals(DomainException.Kind.UNAUTHENTICATED,
                assertThrows(DomainException.class, () -> service.create(null, command(1))).getKind());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void anonymousCallerCannotRead() {
        UUID id = UUID.randomUUID();

        assertThrows(DomainException.class, () -> service.find(null, id));
    }

    @Test
    void anonymousCallerCannotCancel() {
        UUID id = UUID.randomUUID();

        assertThrows(DomainException.class, () -> service.cancel(null, id));
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void chosenSeatsAreReservedInOrder() {
        assertEquals(List.of(1, 3), service.create(owner, seatsCommand(3, 1)).getSeatNumbers());
    }

    @Test
    void occupiedSeatCannotBeChosenAgain() {
        service.create(owner, seatsCommand(3, 1));

        DomainException occupied = assertThrows(DomainException.class, () -> service.create(owner, seatsCommand(3)));

        assertEquals(DomainException.Kind.CONFLICT, occupied.getKind());
        assertEquals(3, events.event.getAvailableSeats());
    }

    @Test
    void cancelledSeatCanBeChosenAgain() {
        Reservation first = service.create(owner, seatsCommand(3, 1));
        service.cancel(owner, first.getId());

        Reservation second = service.create(owner, seatsCommand(3));

        assertEquals(List.of(3), second.getSeatNumbers());
        assertEquals(4, events.event.getAvailableSeats());
    }

    @Test
    void cancelledReservationKeepsItsSeatHistory() {
        Reservation first = service.create(owner, seatsCommand(3, 1));
        service.cancel(owner, first.getId());
        service.create(owner, seatsCommand(3));

        assertEquals(List.of(1, 3), first.getSeatNumbers());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSeatSelections")
    void invalidSeatSelectionDoesNotChangeInventory(List<Integer> selection) {
        CreateReservation command = new CreateReservation(1L, "Ada", "ada@example.com", 2, selection);

        assertEquals(DomainException.Kind.VALIDATION,
                assertThrows(DomainException.class, () -> service.create(owner, command)).getKind());
        assertEquals(5, events.event.getAvailableSeats());
        assertTrue(reservations.values.isEmpty());
    }

    static Stream<List<Integer>> invalidSeatSelections() {
        return Stream.of(List.of(1, 1), List.of(0, 2), List.of(1), List.of(1, 99));
    }

    @Test
    void automaticSelectionSkipsOccupiedSeats() {
        service.create(owner, seatsCommand(1));

        assertEquals(List.of(2, 3), service.create(owner, command(2)).getSeatNumbers());
    }

    @Test
    void firstPageHoldsTheNewestOfTheOwnersReservations() {
        Reservation newest = twoOwnReservationsAndOneForeign().get(1);

        var page = service.listMine(owner, 0, 1);

        assertEquals(2, page.totalElements());
        assertEquals(List.of(newest), page.items());
    }

    @Test
    void secondPageHoldsTheOlderReservation() {
        Reservation first = twoOwnReservationsAndOneForeign().get(0);

        assertEquals(List.of(first), service.listMine(owner, 1, 1).items());
    }

    @Test
    void pageAfterTheLastIsEmpty() {
        twoOwnReservationsAndOneForeign();

        assertTrue(service.listMine(owner, 2, 1).items().isEmpty());
    }

    @Test
    void pageItemsCannotBeModified() {
        twoOwnReservationsAndOneForeign();
        var page = service.listMine(owner, 0, 1);

        assertThrows(UnsupportedOperationException.class, () -> page.items().clear());
    }

    @Test
    void anonymousCallerCannotListReservations() {
        assertThrows(DomainException.class, () -> service.listMine(null, 0, 20));
    }

    @ParameterizedTest(name = "sayfa {0}, boyut {1}")
    @CsvSource({"-1, 20", "0, 0", "0, 101", "2147483647, 100"})
    void rejectsInvalidPagination(int page, int size) {
        assertThrows(DomainException.class, () -> service.listMine(owner, page, size));
    }

    @Test
    void holdLastsFifteenMinutes() {
        assertEquals(NOW.plus(Duration.ofMinutes(15)), service.create(owner, command(2)).getExpiresAt());
    }

    @Test
    void holdExpiresAtTheDeadlineAndRestoresSeats() {
        Reservation result = service.create(owner, command(2));
        clock.advance(Duration.ofMinutes(15));

        assertTrue(service.expire(result.getId()));
        assertEquals(ReservationStatus.EXPIRED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void expiryRestoresSeatsOnlyOnce() {
        Reservation result = service.create(owner, command(2));
        clock.advance(Duration.ofMinutes(15));
        service.expire(result.getId());

        assertFalse(service.expire(result.getId()));
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void expiredReservationKeepsItsSeatNumbersButFreesTheSeats() {
        Reservation result = service.create(owner, command(2));
        clock.advance(Duration.ofMinutes(15));

        service.expire(result.getId());

        assertEquals(List.of(1, 2), result.getSeatNumbers());
        assertTrue(service.listSeats(1L).stream().allMatch(EventSeat::isAvailable));
    }

    @Test
    void newBookingReclaimsExpiredSeatsWithoutWaitingForTheScheduler() {
        Reservation previous = service.create(owner, command(5));
        clock.advance(Duration.ofMinutes(16));

        Reservation next = service.create(owner, command(5));

        assertEquals(ReservationStatus.EXPIRED, previous.getStatus());
        assertEquals(List.of(1, 2, 3, 4, 5), next.getSeatNumbers());
        assertEquals(0, events.event.getAvailableSeats());
    }

    @Test
    void anExpiredCancellationCommitsExpiryInsteadOfThrowingAfterInventoryChanges() {
        Reservation result = service.create(owner, command(1));
        clock.advance(Duration.ofMinutes(15));

        assertEquals(ReservationStatus.EXPIRED, service.cancel(owner, result.getId()).getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void expiredReservationCannotBeCancelledAgain() {
        Reservation result = service.create(owner, command(1));
        clock.advance(Duration.ofMinutes(15));
        service.cancel(owner, result.getId());

        assertThrows(DomainException.class, () -> service.cancel(owner, result.getId()));
    }

    @Test
    void holdEndsAtEventStart() throws ReflectiveOperationException {
        eventStartsIn60Seconds();

        assertEquals(NOW.plusSeconds(60), service.create(owner, command(1)).getExpiresAt());
    }

    @Test
    void holdCanBeExpiredAfterTheEventStarts() throws ReflectiveOperationException {
        eventStartsIn60Seconds();
        Reservation result = service.create(owner, command(1));
        clock.advance(Duration.ofSeconds(60));

        assertTrue(service.expire(result.getId()));
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void startedEventCannotBeReserved() throws ReflectiveOperationException {
        eventStartsIn60Seconds();
        clock.advance(Duration.ofSeconds(60));

        assertThrows(DomainException.class, () -> service.create(owner, command(1)));
    }

    @Test
    void repeatedPaymentCallbackConfirmsTheReservationOnce() {
        Reservation result = service.create(owner, command(2));

        service.confirmPayment(result.getId(), "payment-1", new BigDecimal("300.00"));
        service.confirmPayment(result.getId(), "payment-1", new BigDecimal("300.0"));

        assertEquals(ReservationStatus.CONFIRMED, result.getStatus());
    }

    @Test
    void confirmedReservationDoesNotExpire() {
        Reservation result = paid();

        assertFalse(service.expire(result.getId()));
    }

    @Test
    void cancellingAPaidReservationWaitsForTheRefund() {
        Reservation result = paid();

        assertEquals(ReservationStatus.REFUND_PENDING, service.cancel(owner, result.getId()).getStatus());
        assertEquals(3, events.event.getAvailableSeats());
    }

    @Test
    void reservationAwaitingRefundCannotBeCancelledAgain() {
        Reservation result = paidAndCancelled();

        assertThrows(DomainException.class, () -> service.cancel(owner, result.getId()));
    }

    @Test
    void refundForAnotherPaymentIsRejected() {
        Reservation result = paidAndCancelled();

        assertThrows(DomainException.class, () -> service.completeRefund(result.getId(), "wrong-payment"));
    }

    @Test
    void reservationAwaitingRefundDoesNotExpire() {
        Reservation result = paidAndCancelled();
        clock.advance(Duration.ofHours(2));

        assertFalse(service.expire(result.getId()));
    }

    @Test
    void completedRefundReturnsTheSeats() {
        Reservation result = paidAndCancelled();

        service.completeRefund(result.getId(), "payment-1");

        assertEquals(ReservationStatus.REFUNDED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void duplicateRefundCallbackDoesNotReleaseSeatsTwice() {
        Reservation result = paidAndCancelled();
        service.completeRefund(result.getId(), "payment-1");

        service.completeRefund(result.getId(), "payment-1");

        assertEquals(ReservationStatus.REFUNDED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void latePaymentCallbackAfterTheRefundChangesNothing() {
        Reservation result = paidAndCancelled();
        service.completeRefund(result.getId(), "payment-1");

        service.confirmPayment(result.getId(), "payment-1", new BigDecimal("300.00"));

        assertEquals(ReservationStatus.REFUNDED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void paymentWithTheWrongAmountIsRejected() {
        Reservation result = service.create(owner, command(1));

        assertEquals(DomainException.Kind.VALIDATION, assertThrows(DomainException.class,
                () -> service.confirmPayment(result.getId(), "payment", BigDecimal.ONE)).getKind());
    }

    @Test
    void paymentAfterTheDeadlineIsRejected() {
        Reservation result = service.create(owner, command(1));
        clock.advance(Duration.ofMinutes(15));

        assertEquals(DomainException.Kind.CONFLICT, assertThrows(DomainException.class,
                () -> service.confirmPayment(result.getId(), "payment", new BigDecimal("150.00"))).getKind());
    }

    @Test
    void paymentCannotReviveAnExpiredHold() {
        Reservation result = service.create(owner, command(1));
        clock.advance(Duration.ofMinutes(15));
        service.expire(result.getId());

        assertThrows(DomainException.class,
                () -> service.confirmPayment(result.getId(), "payment", new BigDecimal("150.00")));
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void paymentModuleCanConfirmAPayableHoldRepeatedly() {
        Reservation result = service.create(owner, command(1));

        assertTrue(service.tryConfirmPayment(result.getId(), "payment", new BigDecimal("150.00")));
        assertTrue(service.tryConfirmPayment(result.getId(), "payment", new BigDecimal("150.00")));
        assertEquals(ReservationStatus.CONFIRMED, result.getStatus());
    }

    @Test
    void paymentModuleCannotConfirmWithAnotherPayment() {
        Reservation result = service.create(owner, command(1));
        service.tryConfirmPayment(result.getId(), "payment", new BigDecimal("150.00"));

        assertFalse(service.tryConfirmPayment(result.getId(), "other-payment", new BigDecimal("150.00")));
        assertEquals(4, events.event.getAvailableSeats());
    }

    @Test
    void lateConfirmationReportsFailureAndReleasesTheExpiredHold() {
        Reservation result = service.create(owner, command(2));
        clock.advance(Duration.ofMinutes(15));

        assertFalse(service.tryConfirmPayment(result.getId(), "payment", new BigDecimal("300.00")));
        assertEquals(ReservationStatus.EXPIRED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void cancelledHoldCannotBeConfirmedByTheTolerantCallbackEither() {
        Reservation result = service.create(owner, command(1));
        service.cancel(owner, result.getId());

        assertFalse(service.tryConfirmPayment(result.getId(), "payment", new BigDecimal("150.00")));
        assertEquals(ReservationStatus.CANCELLED, result.getStatus());
        assertEquals(5, events.event.getAvailableSeats());
    }

    @Test
    void aConfirmedReservationCannotBeCancelledAfterTheEventStarts() {
        Reservation result = service.create(owner, command(1));
        service.confirmPayment(result.getId(), "payment", new BigDecimal("150.00"));
        clock.advance(Duration.ofHours(1));

        assertThrows(DomainException.class, () -> service.cancel(owner, result.getId()));
        assertEquals(ReservationStatus.CONFIRMED, result.getStatus());
        assertEquals(4, events.event.getAvailableSeats());
    }

    private CreateReservation seatsCommand(Integer... numbers) {
        return new CreateReservation(1L, "Ada", "ada@example.com", numbers.length, List.of(numbers));
    }

    /** Sahibin bir saniye arayla iki kaydı ve başka bir kullanıcının bir kaydı; dönen liste eskiden yeniye. */
    private List<Reservation> twoOwnReservationsAndOneForeign() {
        Reservation first = service.create(owner, command(1));
        clock.advance(Duration.ofSeconds(1));
        Reservation newest = service.create(owner, command(1));
        service.create(UUID.randomUUID(), command(1));
        return List.of(first, newest);
    }

    private Reservation legacyReservation() throws ReflectiveOperationException {
        Reservation legacy = service.create(owner, command(1));
        Field ownerField = Reservation.class.getDeclaredField("userId");
        ownerField.setAccessible(true);
        ownerField.set(legacy, null);
        return legacy;
    }

    private void eventStartsIn60Seconds() throws ReflectiveOperationException {
        Field start = Event.class.getDeclaredField("startsAt");
        start.setAccessible(true);
        start.set(events.event, NOW.plusSeconds(60));
    }

    private Reservation paid() {
        Reservation result = service.create(owner, command(2));
        service.confirmPayment(result.getId(), "payment-1", new BigDecimal("300.00"));
        return result;
    }

    private Reservation paidAndCancelled() {
        Reservation result = paid();
        service.cancel(owner, result.getId());
        return result;
    }

    private static class MemoryEvents implements EventRepository {
        private Event event;

        MemoryEvents(Event event) {
            this.event = event;
        }

        @Override
        public List<Event> findUpcoming(Instant now) {
            return event != null && event.getStartsAt().isAfter(now) ? List.of(event) : List.of();
        }

        @Override
        public Optional<Event> findById(Long id) {
            return event != null && event.getId().equals(id) ? Optional.of(event) : Optional.empty();
        }

        @Override
        public Optional<Event> findByIdForUpdate(Long id) {
            return findById(id);
        }

        @Override
        public Event save(Event saved) {
            event = saved;
            return saved;
        }

        @Override
        public List<Event> search(EventCriteria criteria, int offset, int size) {
            return findUpcoming(criteria.now());
        }

        @Override
        public long count(EventCriteria criteria) {
            return findUpcoming(criteria.now()).size();
        }

        @Override
        public List<Event> findInactive(int offset, int size) {
            return List.of();
        }

        @Override
        public long countInactive() {
            return 0;
        }
    }

    private static class MemoryReservations implements ReservationRepository {
        private final Map<UUID, Reservation> values = new HashMap<>();

        @Override
        public Optional<Reservation> findOwned(UUID id, UUID userId, boolean forUpdate) {
            return Optional.ofNullable(values.get(id)).filter(r -> userId.equals(r.getUserId()));
        }

        @Override
        public boolean exists(UUID id) {
            return values.containsKey(id);
        }

        @Override
        public void save(Reservation reservation) {
            values.put(reservation.getId(), reservation);
        }

        @Override
        public Optional<Long> findOwnedEventId(UUID id, UUID userId) {
            return findOwned(id, userId, false).map(Reservation::getEventId);
        }

        @Override
        public Optional<Long> findEventId(UUID id) {
            return Optional.ofNullable(values.get(id)).map(Reservation::getEventId);
        }

        @Override
        public Optional<Reservation> findByIdForUpdate(UUID id) {
            return Optional.ofNullable(values.get(id));
        }

        @Override
        public List<Reservation> findDueForEventForUpdate(Long eventId, Instant now) {
            return values.values().stream().filter(r -> eventId.equals(r.getEventId()) && r.isDue(now)).toList();
        }

        @Override
        public List<UUID> findDueIds(Instant now, int limit) {
            return values.values().stream().filter(r -> r.isDue(now)).limit(limit).map(Reservation::getId).toList();
        }

        @Override
        public List<Reservation> findPageByOwner(UUID userId, int offset, int size) {
            return values.values().stream().filter(r -> userId.equals(r.getUserId()))
                    .sorted(Comparator.comparing(Reservation::getCreatedAt).thenComparing(Reservation::getId).reversed())
                    .skip(offset).limit(size).toList();
        }

        @Override
        public long countByOwner(UUID userId) {
            return values.values().stream().filter(r -> userId.equals(r.getUserId())).count();
        }
    }

    private static class MemorySeats implements SeatRepository {
        private final Map<Long, List<EventSeat>> values = new HashMap<>();

        @Override
        public int highestAssignedNumber(Long eventId) {
            return values.getOrDefault(eventId, List.of()).stream().filter(seat -> !seat.isAvailable())
                    .mapToInt(EventSeat::getNumber).max().orElse(0);
        }

        @Override
        public void trimUnassignedSeats(Long eventId, int capacity) {
            values.getOrDefault(eventId, new ArrayList<>()).removeIf(seat -> seat.isAvailable() && seat.getNumber() > capacity);
        }

        @Override
        public void ensureSeats(Long eventId, int capacity) {
            values.computeIfAbsent(eventId, ignored -> {
                List<EventSeat> result = new ArrayList<>();
                for (int number = 1; number <= capacity; number++) {
                    result.add(EventSeat.available(eventId, number));
                }
                return result;
            });
        }

        @Override
        public List<EventSeat> findByEvent(Long eventId) {
            return values.getOrDefault(eventId, List.of());
        }

        @Override
        public List<EventSeat> findAvailableForUpdate(Long eventId, int quantity) {
            return findByEvent(eventId).stream().filter(EventSeat::isAvailable).limit(quantity).toList();
        }

        @Override
        public List<EventSeat> findSelectedForUpdate(Long eventId, List<Integer> numbers) {
            return findByEvent(eventId).stream().filter(s -> numbers.contains(s.getNumber())).toList();
        }

        @Override
        public void assign(List<EventSeat> selected, UUID reservationId) {
            selected.forEach(seat -> seat.assignTo(reservationId));
        }

        @Override
        public int release(UUID reservationId) {
            List<EventSeat> result = values.values().stream().flatMap(List::stream)
                    .filter(s -> reservationId.equals(s.getReservationId())).toList();
            result.forEach(s -> s.release(reservationId));
            return result.size();
        }
    }

    private static class MutableClock extends Clock {
        private Instant current = NOW;

        void advance(Duration duration) { current = current.plus(duration); }

        @Override
        public Instant instant() { return current; }

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override
        public Clock withZone(ZoneId zone) { return Clock.fixed(current, zone); }
    }
}
