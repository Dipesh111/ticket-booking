package com.ticketbooking.booking;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> lock(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.reference = :reference")
    Optional<Booking> lockByReference(String reference);

    /** Only the id, so that the row is read fresh once it has been locked. */
    @Query("select b.id from Booking b where b.userId = :userId and b.show.id = :showId"
            + " and b.status = com.ticketbooking.booking.Booking.Status.HELD order by b.createdAt desc limit 1")
    Optional<UUID> activeHold(UUID userId, UUID showId);

    boolean existsByReference(String reference);

    Page<Booking> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable page);

    Optional<Booking> findFirstByUserIdAndShowIdAndStatusOrderByCreatedAtDesc(UUID userId, UUID showId, Booking.Status status);

    @Query("select b.id from Booking b where b.status = com.ticketbooking.booking.Booking.Status.HELD and b.holdExpiresAt <= :now")
    List<UUID> dueToExpire(Instant now);

    @Query("select b.id from Booking b where b.status = com.ticketbooking.booking.Booking.Status.HELD"
            + " and b.holdExpiresAt <= :now and b.show.id = :showId")
    List<UUID> dueToExpire(UUID showId, Instant now);

    @Query("select s.seatCode from BookingSeat s where s.showId = :showId and s.active = true")
    List<String> soldSeats(UUID showId);

    @Query("select s.seatCode from BookingSeat s where s.showId = :showId and s.active = true and s.seatCode in :codes")
    List<String> soldAmong(UUID showId, Collection<String> codes);
}
