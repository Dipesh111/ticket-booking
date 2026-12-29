package com.ticketbooking.event;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "events")
@Getter
@Setter
@NoArgsConstructor
public class Event {
    public enum Category { MUSIC, COMEDY, THEATRE, SPORTS }

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    private UUID id;
    private String title;
    @Enumerated(EnumType.STRING)
    private Category category;
    private String language;
    private String description;
    private int durationMinutes;
    private int minAge;
    private BigDecimal pricePremium;
    private BigDecimal priceGold;
    private BigDecimal priceSilver;
    @ManyToOne(fetch = FetchType.LAZY)
    private Venue venue;
    private UUID organiserId;
    @Enumerated(EnumType.STRING)
    private Status status;
    private String reviewNote;
    private Instant createdAt;

    public BigDecimal price(SeatLayout.Tier tier) {
        return switch (tier) {
            case PREMIUM -> pricePremium;
            case GOLD -> priceGold;
            case SILVER -> priceSilver;
        };
    }
}
