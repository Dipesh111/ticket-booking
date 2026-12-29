package com.ticketbooking.booking;

import java.util.List;
import java.util.UUID;

/**
 * Published inside the transaction and handled after it commits. Emails and the live seat map listen to it.
 * Moving to Kafka later means adding one more listener that forwards these.
 */
public record BookingEvent(Type type, UUID bookingId, UUID showId, List<String> freedSeats) {
    public enum Type { HELD, CONFIRMED, RELEASED, CANCELLED, REFUNDED }
}
