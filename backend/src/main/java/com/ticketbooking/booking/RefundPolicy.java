package com.ticketbooking.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * More than 24 hours before the show: 100%. From 24 hours down to 4 hours: 50%. Less than 4 hours: nothing.
 * The booking fee is never refunded when the customer cancels.
 */
public final class RefundPolicy {
    private RefundPolicy() {}

    public static int percent(Instant now, Instant startsAt) {
        Duration left = Duration.between(now, startsAt);
        if (left.compareTo(Duration.ofHours(24)) > 0) {
            return 100;
        }
        return left.compareTo(Duration.ofHours(4)) >= 0 ? 50 : 0;
    }

    public static BigDecimal amount(BigDecimal seatTotal, BigDecimal discount, int percent) {
        return seatTotal.subtract(discount).multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
