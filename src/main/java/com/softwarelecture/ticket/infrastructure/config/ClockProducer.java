package com.softwarelecture.ticket.infrastructure.config;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import java.time.Clock;
import java.time.Duration;

@ApplicationScoped
public class ClockProducer {
    /** PostgreSQL zaman damgaları mikrosaniye tutar; yazılan ve geri okunan an aynı kalsın. */
    private static final Duration DATABASE_PRECISION = Duration.ofNanos(1_000);

    @Produces
    public Clock clock() {
        return Clock.tick(Clock.systemUTC(), DATABASE_PRECISION);
    }
}
