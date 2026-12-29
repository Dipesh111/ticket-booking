package com.ticketbooking.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findFirstByBookingIdAndIdempotencyKey(UUID bookingId, String key);

    boolean existsByBookingIdAndStatus(UUID bookingId, Payment.Status status);

    List<Payment> findByBookingIdOrderByCreatedAt(UUID bookingId);

    Optional<Payment> findByGatewayRef(String gatewayRef);

    /** Only the id, so that the payment is read fresh once its booking has been locked. */
    @Query("select p.bookingId from Payment p where p.gatewayRef = :gatewayRef")
    Optional<UUID> bookingIdOf(String gatewayRef);

    @Query("select p.gatewayRef from Payment p where p.callbackAt <= :now")
    List<String> callbacksDue(Instant now);
}
