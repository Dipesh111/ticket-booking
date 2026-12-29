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
@Table(name = "payments")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class Payment {
    public enum Method { UPI, CARD, NET_BANKING }

    public enum Status { PENDING, SUCCESS, FAILED }

    /** What the fake payment service should do. Only honoured in test mode. */
    public enum Simulate { SUCCESS, DECLINED, TIMEOUT, DUPLICATE_CALLBACK }

    @Id
    private UUID id;
    private UUID bookingId;
    private String idempotencyKey;
    private String gatewayRef;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private Method method;
    @Setter
    @Enumerated(EnumType.STRING)
    private Status status;
    /** When the fake payment service will call back. Empty when no call is due. */
    @Setter
    private Instant callbackAt;
    private Instant createdAt;
}
