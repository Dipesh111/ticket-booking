package com.ticketbooking.booking;

import com.ticketbooking.event.SeatLayout;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A seat in a booking. It becomes active when the booking is paid, and inactive again when it is cancelled. */
@Entity
@Table(name = "booking_seats")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BookingSeat {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY)
    private Booking booking;
    private UUID showId;
    private String seatCode;
    @Enumerated(EnumType.STRING)
    private SeatLayout.Tier tier;
    private BigDecimal price;
    @Setter
    private boolean active;
    /** Always true in a correct app. Only the double-booking practice bug writes false. */
    private boolean guarded;
}
