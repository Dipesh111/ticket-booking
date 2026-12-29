package com.ticketbooking.booking;

import com.ticketbooking.testing.TestControls;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Background work. Every step locks its booking and checks the status, so several copies of the app can run it safely. */
@Slf4j
@Component
@RequiredArgsConstructor
class BookingJobs {
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final BookingService booking;
    private final PaymentService payment;
    private final TestControls controls;

    @Scheduled(fixedDelay = 2000)
    void run() {
        each(bookings.dueToExpire(controls.now()), booking::expire);
        each(payments.callbacksDue(controls.now()), ref -> payment.callback(ref, Payment.Status.SUCCESS));
        each(refunds.due(controls.now()), payment::completeRefund);
    }

    private <T> void each(List<T> items, Consumer<T> work) {
        for (T item : items) {
            try {
                work.accept(item);
            } catch (RuntimeException e) {
                log.error("Background job failed for {}", item, e);
            }
        }
    }
}
