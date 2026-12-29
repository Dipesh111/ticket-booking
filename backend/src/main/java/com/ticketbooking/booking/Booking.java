package com.ticketbooking.booking;

import com.ticketbooking.event.Show;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bookings")
@Getter
@Setter
@NoArgsConstructor
public class Booking {
    public enum Status { HELD, CONFIRMED, EXPIRED, CANCELLED, REFUNDED }

    @Id
    private UUID id;
    private String reference;
    private UUID userId;
    @ManyToOne(fetch = FetchType.LAZY)
    private Show show;
    @Enumerated(EnumType.STRING)
    private Status status;
    private BigDecimal seatTotal;
    private BigDecimal discount = BigDecimal.ZERO;
    private BigDecimal fee;
    private BigDecimal total;
    private String couponCode;
    private Instant holdExpiresAt;
    private String ticketCode;
    private Instant createdAt;
    private Instant confirmedAt;
    private Instant cancelledAt;
    private Instant scannedAt;
    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL)
    private List<BookingSeat> seats = new ArrayList<>();

    public List<String> seatCodes() {
        return seats.stream().map(BookingSeat::getSeatCode).toList();
    }

    public void discount(String code, BigDecimal amount) {
        this.couponCode = code;
        this.discount = amount;
        this.total = seatTotal.subtract(amount).add(fee);
    }
}
