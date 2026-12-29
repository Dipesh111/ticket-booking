package com.ticketbooking.booking;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "refunds")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class Refund {
    public enum Reason { CANCELLED, LATE_PAYMENT }

    public enum Status { PENDING, COMPLETED }

    @Id
    private UUID id;
    private UUID bookingId;
    private UUID paymentId;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private Reason reason;
    @Setter
    @Enumerated(EnumType.STRING)
    private Status status;
    private Instant processAt;
    private Instant createdAt;
    @Setter
    private Instant completedAt;
}
