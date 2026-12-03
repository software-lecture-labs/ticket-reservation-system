package com.softwarelecture.ticket.domain.model;

import com.softwarelecture.ticket.domain.exception.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventTest {
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");
    private static final Instant FUTURE = NOW.plusSeconds(60);
    private static final Venue VENUE = Venue.create("Ankara Sahne", "Ankara", "Kızılay");
    private static final Category CATEGORY = Category.create("Tiyatro");

    private Event scheduled(int capacity) {
        return Event.schedule("Konser", VENUE, CATEGORY, NOW.plusSeconds(3600), capacity, new BigDecimal("125.50"), NOW);
    }

    private Event event(int capacity) {
        return Event.create("Konser", "Sahne", NOW.plusSeconds(3600), capacity, new BigDecimal("125.50"));
    }

    private static DomainException.Kind kindOf(Executable action) {
        return assertThrows(DomainException.class, action).getKind();
    }

    @Test
    void scheduleCopiesVenueNameAndStartsActive() {
        Event event = scheduled(5);

        assertEquals("Ankara Sahne", event.getVenue());
        assertEquals(5, event.getAvailableSeats());
        assertTrue(event.isActive());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSchedules")
    void scheduleRejectsPastOrCurrentStartAndMissingLinks(String reason, Instant start, Venue venue,
            Category category) {
        assertEquals(DomainException.Kind.VALIDATION,
                kindOf(() -> Event.schedule("Konser", venue, category, start, 5, BigDecimal.TEN, NOW)));
    }

    static Stream<Arguments> invalidSchedules() {
        return Stream.of(
                Arguments.of("başlangıç şimdi", NOW, VENUE, CATEGORY),
                Arguments.of("başlangıç geçmişte", NOW.minusSeconds(1), VENUE, CATEGORY),
                Arguments.of("başlangıç yok", null, VENUE, CATEGORY),
                Arguments.of("mekân yok", FUTURE, null, CATEGORY),
                Arguments.of("kategori yok", FUTURE, VENUE, null));
    }

    @Test
    void zeroPriceIsAllowed() {
        Event free = Event.schedule("Ücretsiz", VENUE, CATEGORY, FUTURE, 5, BigDecimal.ZERO, NOW);

        assertEquals(0, free.getTicketPrice().signum());
    }

    @Test
    void scheduleRejectsNegativePrice() {
        BigDecimal price = new BigDecimal("-0.01");

        assertThrows(DomainException.class, () -> Event.schedule("X", VENUE, CATEGORY, FUTURE, 5, price, NOW));
    }

    @Test
    void scheduleRejectsOversizedCapacity() {
        int capacity = Event.MAX_CAPACITY + 1;

        assertThrows(DomainException.class,
                () -> Event.schedule("X", VENUE, CATEGORY, FUTURE, capacity, BigDecimal.ONE, NOW));
    }

    @Test
    void reviseUpdatesTheEventDetails() {
        Event event = scheduled(10);

        event.revise("Yeni ad", VENUE, CATEGORY, NOW.plusSeconds(7200), 10, new BigDecimal("50.00"), NOW);

        assertEquals("Yeni ad", event.getTitle());
        assertEquals(new BigDecimal("50.00"), event.getTicketPrice());
    }

    @Test
    void shrinkingCapacityKeepsOccupiedSeats() {
        Event event = scheduled(10);
        event.reserve(4, NOW);

        event.revise("Konser", VENUE, CATEGORY, NOW.plusSeconds(7200), 6, new BigDecimal("50.00"), NOW);

        assertEquals(6, event.getCapacity());
        assertEquals(2, event.getAvailableSeats());
    }

    @Test
    void growingCapacityKeepsOccupiedSeats() {
        Event event = scheduled(10);
        event.reserve(4, NOW);

        event.revise("Konser", VENUE, CATEGORY, NOW.plusSeconds(7200), 20, new BigDecimal("50.00"), NOW);

        assertEquals(16, event.getAvailableSeats());
    }

    @Test
    void reviseCannotShrinkCapacityBelowOccupiedSeats() {
        Event event = scheduled(10);
        event.reserve(4, NOW);
        Instant start = NOW.plusSeconds(3600);

        assertEquals(DomainException.Kind.CONFLICT,
                kindOf(() -> event.revise("Konser", VENUE, CATEGORY, start, 3, BigDecimal.TEN, NOW)));
        assertEquals(10, event.getCapacity());
        assertEquals(6, event.getAvailableSeats());
    }

    @Test
    void startedEventCannotBeRevised() {
        Event event = scheduled(5);
        Instant later = NOW.plusSeconds(7200);
        Instant newStart = later.plusSeconds(60);

        assertEquals(DomainException.Kind.CONFLICT,
                kindOf(() -> event.revise("Konser", VENUE, CATEGORY, newStart, 5, BigDecimal.TEN, later)));
    }

    @Test
    void deactivatedEventIsNotActive() {
        Event event = scheduled(5);

        event.deactivate();

        assertFalse(event.isActive());
    }

    @Test
    void inactiveEventRejectsReservations() {
        Event event = scheduled(5);
        event.deactivate();

        assertEquals(DomainException.Kind.CONFLICT, kindOf(() -> event.reserve(1, NOW)));
        assertEquals(5, event.getAvailableSeats());
    }

    @Test
    void reactivatedEventAcceptsReservations() {
        Event event = scheduled(5);
        event.deactivate();
        event.activate();

        event.reserve(1, NOW);

        assertEquals(4, event.getAvailableSeats());
    }

    @Test
    void reservingReducesAvailableSeats() {
        Event event = event(5);

        event.reserve(2, NOW);

        assertEquals(3, event.getAvailableSeats());
    }

    @Test
    void releasingRestoresAvailableSeats() {
        Event event = event(5);
        event.reserve(2, NOW);

        event.release(2, NOW);

        assertEquals(5, event.getAvailableSeats());
    }

    @Test
    void soldOutEventCannotBeOversold() {
        Event event = event(1);
        event.reserve(1, NOW);

        DomainException error = assertThrows(DomainException.class, () -> event.reserve(1, NOW));

        assertEquals(DomainException.Kind.CONFLICT, error.getKind());
        assertEquals(0, event.getAvailableSeats());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 11})
    void rejectsInvalidQuantity(int quantity) {
        Event event = event(20);

        assertThrows(DomainException.class, () -> event.reserve(quantity, NOW));
        assertEquals(20, event.getAvailableSeats());
    }

    @Test
    void cannotReserveAtStart() {
        Event event = event(2);
        Instant start = event.getStartsAt();

        assertThrows(DomainException.class, () -> event.reserve(1, start));
        assertEquals(2, event.getAvailableSeats());
    }

    @Test
    void cannotReleaseAtStart() {
        Event event = event(2);
        event.reserve(1, NOW);
        Instant start = event.getStartsAt();

        assertThrows(DomainException.class, () -> event.release(1, start));
        assertEquals(1, event.getAvailableSeats());
    }

    @Test
    void cannotReleaseMoreThanReserved() {
        Event event = event(3);

        assertThrows(DomainException.class, () -> event.release(1, NOW));
        assertEquals(3, event.getAvailableSeats());
    }

    @Test
    void rejectsZeroCapacity() {
        assertThrows(DomainException.class, () -> event(0));
    }

    @Test
    void rejectsBlankTitle() {
        assertThrows(DomainException.class, () -> Event.create(" ", "Sahne", NOW, 5, BigDecimal.ONE));
    }

    @Test
    void rejectsNegativePrice() {
        BigDecimal price = new BigDecimal("-1");

        assertThrows(DomainException.class, () -> Event.create("Konser", "Sahne", NOW, 5, price));
    }

    @Test
    void rejectsPriceWithMoreThanTwoDecimals() {
        BigDecimal price = new BigDecimal("1.001");

        assertThrows(DomainException.class, () -> Event.create("Konser", "Sahne", NOW, 5, price));
    }
}
