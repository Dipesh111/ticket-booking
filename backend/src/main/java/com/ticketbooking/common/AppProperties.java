package com.ticketbooking.common;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(
        boolean testMode, String testKey,
        String jwtSecret, String ticketSecret, String webhookSecret,
        Duration tokenTtl, Duration holdTtl, int maxSeats, BigDecimal feePerSeat,
        String mailFrom, ZoneId zone, String adminEmail, String adminPassword) {

    public AppProperties {
        if (!testMode && Stream.of(jwtSecret, ticketSecret, webhookSecret)
                .anyMatch(s -> s == null || s.length() < 32 || s.startsWith("local-only-"))) {
            throw new IllegalStateException(
                    "Set JWT_SECRET, TICKET_SECRET and WEBHOOK_SECRET to random values of 32 characters or more, "
                            + "or set APP_TEST_MODE=true for a local test copy.");
        }
    }
}
