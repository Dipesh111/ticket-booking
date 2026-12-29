package com.ticketbooking.booking;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Counts business events, so Grafana can show holds, sales and refunds as well as technical numbers. */
@Component
@RequiredArgsConstructor
class BookingMetrics {
    private final MeterRegistry registry;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void count(BookingEvent e) {
        registry.counter("ticketbooking.bookings", "event", e.type().name().toLowerCase()).increment();
    }
}
