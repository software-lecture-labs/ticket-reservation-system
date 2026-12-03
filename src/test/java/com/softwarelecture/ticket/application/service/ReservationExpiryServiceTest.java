package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.domain.repository.ReservationRepository;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReservationExpiryServiceTest {
    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");

    private final List<UUID> due = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    private final List<Object> query = new ArrayList<>();
    private final List<UUID> expired = new ArrayList<>();
    private UUID failing;

    @Test
    void sweepAsksForAtMostOneHundredDueHoldsAtTheCurrentTime() {
        sweep();

        assertEquals(List.of(NOW, 100), query);
    }

    @Test
    void sweepExpiresEveryDueHold() {
        sweep();

        assertEquals(due, expired);
    }

    @Test
    void sweepContinuesAfterAFailure() {
        failing = due.get(1);

        sweep();

        assertEquals(due, expired);
    }

    private void sweep() {
        ReservationRepository reservations = ReservationRepository.class.cast(Proxy.newProxyInstance(
                ReservationRepository.class.getClassLoader(), new Class<?>[]{ReservationRepository.class},
                (proxy, method, args) -> {
                    assertEquals("findDueIds", method.getName());
                    query.add(args[0]);
                    query.add(args[1]);
                    return due;
                }));
        ReservationService service = new ReservationService() {
            @Override
            public boolean expire(UUID id) {
                expired.add(id);
                if (id.equals(failing)) {
                    throw new IllegalStateException("deneme hatası");
                }
                return true;
            }
        };
        ReservationExpiryService expiry = new ReservationExpiryService();
        expiry.inject(reservations, service, Clock.fixed(NOW, ZoneOffset.UTC));

        // Beklenen hata kaydı test çıktısını doldurmasın.
        Logger logger = Logger.getLogger(ReservationExpiryService.class.getName());
        Level previous = logger.getLevel();
        logger.setLevel(Level.OFF);
        try {
            expiry.sweep();
        } finally {
            logger.setLevel(previous);
        }
    }
}
