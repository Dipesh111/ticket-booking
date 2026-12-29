package com.ticketbooking.booking;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "coupons")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class Coupon {
    public enum Kind { PERCENT, FLAT }

    @Id
    private String code;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private BigDecimal amount;
    private BigDecimal maxDiscount;
    private BigDecimal minTotal;
    private Instant validFrom;
    private Instant validUntil;
    private Integer usageLimit;
    private int used;

    /** Discount on the seat total. It never goes above the seat total, and the booking fee is never discounted. */
    public BigDecimal discountOn(BigDecimal seatTotal) {
        BigDecimal d = kind == Kind.FLAT ? amount
                : seatTotal.multiply(amount).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (maxDiscount != null) {
            d = d.min(maxDiscount);
        }
        return d.min(seatTotal).setScale(2, RoundingMode.HALF_UP);
    }
}
