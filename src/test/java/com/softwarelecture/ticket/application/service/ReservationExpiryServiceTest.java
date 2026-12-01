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

    @Test
    void sweepAsksForDueHoldsAtTheCurrentTimeAndContinuesAfterAFailure() {
        List<UUID> due = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        List<Object> query = new ArrayList<>();
        ReservationRepository reservations = ReservationRepository.class.cast(Proxy.newProxyInstance(
                ReservationRepository.class.getClassLoader(), new Class<?>[]{ReservationRepository.class},
                (proxy, method, args) -> {
                    assertEquals("findDueIds", method.getName());
                    query.add(args[0]);
                    query.add(args[1]);
                    return due;
                }));
        List<UUID> expired = new ArrayList<>();
        ReservationService service = new ReservationService() {
            @Override
            public boolean expire(UUID id) {
                expired.add(id);
                if (id.equals(due.get(1))) {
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

        assertEquals(List.of(NOW, 100), query);
        assertEquals(due, expired);
    }
}
