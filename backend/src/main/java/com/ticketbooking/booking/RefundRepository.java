package com.ticketbooking.booking;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RefundRepository extends JpaRepository<Refund, UUID> {
    List<Refund> findByBookingIdOrderByCreatedAt(UUID bookingId);

    @Query("select r.bookingId from Refund r where r.id = :id")
    UUID bookingIdOf(UUID id);

    @Query("select r.id from Refund r where r.status = com.ticketbooking.booking.Refund.Status.PENDING and r.processAt <= :now")
    List<UUID> due(Instant now);
}
