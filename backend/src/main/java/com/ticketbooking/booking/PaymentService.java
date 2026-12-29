package com.ticketbooking.booking;

import com.ticketbooking.booking.BookingService.PaymentView;
import com.ticketbooking.common.ApiException;
import com.ticketbooking.testing.Bug;
import com.ticketbooking.testing.TestControls;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Talks to a fake payment service that is built into the app. No real money moves. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    private final BookingService booking;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final CouponRepository coupons;
    private final TestControls controls;
    private final ApplicationEventPublisher events;

    /** Sending the same key again returns the first result, so a double click or a retry never charges twice. */
    @Transactional
    public PaymentView pay(UUID userId, UUID bookingId, String key, Payment.Method method, Payment.Simulate simulate) {
        Booking b = booking.mineLocked(userId, bookingId);
        boolean doubleCharge = controls.on(Bug.DOUBLE_CHARGE);
        if (!doubleCharge) {
            var earlier = payments.findFirstByBookingIdAndIdempotencyKey(bookingId, key);
            if (earlier.isPresent()) {
                return PaymentView.of(earlier.get());
            }
        }
        boolean again = doubleCharge && b.getStatus() == Booking.Status.CONFIRMED;
        if (!again) {
            booking.requireHeld(b);
        }
        if (payments.existsByBookingIdAndStatus(bookingId, Payment.Status.PENDING)) {
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "We are still checking your last payment. Do not pay again yet.");
        }
        if (b.getCouponCode() != null && !again) {
            coupons.findById(b.getCouponCode()).ifPresent(c -> booking.checkCoupon(c, b.getSeatTotal()));
        }

        Payment.Simulate outcome = controls.enabled() && simulate != null ? simulate : Payment.Simulate.SUCCESS;
        Instant now = controls.now();
        Payment.Status status = switch (outcome) {
            case SUCCESS, DUPLICATE_CALLBACK -> Payment.Status.SUCCESS;
            case DECLINED -> Payment.Status.FAILED;
            case TIMEOUT -> Payment.Status.PENDING;
        };
        Instant callbackAt = switch (outcome) {
            case TIMEOUT -> now.plusSeconds(10);
            case DUPLICATE_CALLBACK -> now.plusSeconds(2);
            default -> null;
        };
        Payment p = payments.save(new Payment(UUID.randomUUID(), bookingId, key,
                "FAKE-" + UUID.randomUUID().toString().substring(0, 18), b.getTotal(), method, status, callbackAt, now));
        if (status == Payment.Status.SUCCESS && !again) {
            if (b.getCouponCode() != null && coupons.use(b.getCouponCode()) == 0) {
                throw ApiException.bad("COUPON_USED_UP", "This code has been used up. Remove it and pay again.");
            }
            booking.confirm(b);
        }
        return PaymentView.of(p);
    }

    /** The payment service may call late, or more than once. Only the first call for a pending payment changes anything. */
    @Transactional
    public void callback(String gatewayRef, Payment.Status result) {
        UUID bookingId = payments.bookingIdOf(gatewayRef)
                .orElseThrow(() -> ApiException.notFound("Payment"));
        Booking b = bookings.lock(bookingId).orElseThrow();
        // Read only now that the booking is locked: another call may have settled it while we waited.
        Payment p = payments.findByGatewayRef(gatewayRef).orElseThrow();
        p.setCallbackAt(null);
        if (p.getStatus() != Payment.Status.PENDING) {
            log.info("Ignored a repeated callback for payment {}", p.getId());
            return;
        }
        p.setStatus(result);
        if (result != Payment.Status.SUCCESS) {
            return;
        }
        Instant now = controls.now();
        boolean inTime = b.getStatus() == Booking.Status.HELD && b.getHoldExpiresAt().isAfter(now);
        if (inTime) {
            if (b.getCouponCode() != null) {
                coupons.use(b.getCouponCode());
            }
            booking.confirm(b);
        } else if (!controls.on(Bug.LATE_PAYMENT_NOT_REFUNDED)) {
            refunds.save(new Refund(UUID.randomUUID(), bookingId, p.getId(), p.getAmount(), Refund.Reason.LATE_PAYMENT,
                    Refund.Status.PENDING, now.plusSeconds(5), now, null));
        }
    }

    @Transactional
    public void completeRefund(UUID refundId) {
        Booking b = bookings.lock(refunds.bookingIdOf(refundId)).orElseThrow();
        Refund r = refunds.findById(refundId).orElseThrow();
        if (r.getStatus() == Refund.Status.COMPLETED) {
            return;
        }
        r.setStatus(Refund.Status.COMPLETED);
        r.setCompletedAt(controls.now());
        if (b.getStatus() == Booking.Status.CANCELLED) {
            b.setStatus(Booking.Status.REFUNDED);
        }
        events.publishEvent(new BookingEvent(BookingEvent.Type.REFUNDED, b.getId(), b.getShow().getId(), java.util.List.of()));
    }
}
