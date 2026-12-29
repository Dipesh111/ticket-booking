package com.ticketbooking;

import static org.assertj.core.api.Assertions.assertThat;

import com.ticketbooking.booking.RefundPolicy;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RefundPolicyTest {
    @ParameterizedTest
    @CsvSource({"86401,100", "86400,50", "86399,50", "14401,50", "14400,50", "14399,0", "0,0"})
    void percentChangesExactlyAtTheLimits(long secondsBeforeShow, int percent) {
        Instant now = Instant.parse("2027-01-02T10:00:00Z");
        assertThat(RefundPolicy.percent(now, now.plusSeconds(secondsBeforeShow))).isEqualTo(percent);
    }

    @Test
    void refundLeavesOutTheDiscount() {
        assertThat(RefundPolicy.amount(new BigDecimal("1800"), new BigDecimal("180"), 50)).isEqualByComparingTo("810.00");
    }
}
