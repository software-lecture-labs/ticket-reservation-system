package com.softwarelecture.ticket.infrastructure.scheduling;

import com.softwarelecture.ticket.application.service.ReservationExpiryService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReservationExpiryJobTest {
    @Test
    void eachScheduledRunSweepsOnce() {
        AtomicInteger sweeps = new AtomicInteger();
        ReservationExpiryJob job = new ReservationExpiryJob();
        job.inject(new ReservationExpiryService() {
            @Override
            public void sweep() {
                sweeps.incrementAndGet();
            }
        });

        job.releaseExpiredHolds();
        job.releaseExpiredHolds();

        assertEquals(2, sweeps.get());
    }
}
