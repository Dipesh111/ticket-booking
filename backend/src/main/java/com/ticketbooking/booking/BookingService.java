package com.ticketbooking.booking;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.common.Signer;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.EventRepositories;
import com.ticketbooking.event.SeatLayout;
import com.ticketbooking.event.Show;
import com.ticketbooking.testing.Bug;
import com.ticketbooking.testing.TestControls;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Seat map, holds, coupons, cancellation and tickets. Payments are in PaymentService. */
@Service
@RequiredArgsConstructor
public class BookingService {
    private static final String REFERENCE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final CouponRepository coupons;
    private final EventRepositories.Shows shows;
    private final SeatHolds holds;
    private final TestControls controls;
    private final AppProperties props;
    private final ApplicationEventPublisher events;

    public enum SeatStatus { AVAILABLE, HELD, SOLD, YOURS }

    public record SeatView(String code, int number, SeatStatus status) {}

    public record RowView(String row, SeatLayout.Tier tier, BigDecimal price, List<SeatView> seats) {}

    public record SeatMap(UUID showId, UUID eventId, String eventTitle, String venue, Instant startsAt, int maxSeats,
                          UUID yourBookingId, List<RowView> rows) {}

    public record BookedSeat(String code, SeatLayout.Tier tier, BigDecimal price) {}

    public record PaymentView(UUID id, BigDecimal amount, Payment.Method method, Payment.Status status, Instant createdAt) {
        static PaymentView of(Payment p) {
            return new PaymentView(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(), p.getCreatedAt());
        }
    }

    public record RefundView(BigDecimal amount, Refund.Reason reason, Refund.Status status) {}

    public record BookingView(UUID id, String reference, Booking.Status status, UUID showId, UUID eventId, String eventTitle,
                              Event.Category category, String venue, String address, String city, Instant startsAt,
                              List<BookedSeat> seats, BigDecimal seatTotal, BigDecimal discount, String couponCode, BigDecimal fee,
                              BigDecimal total, long holdSecondsLeft, String ticketCode, Instant createdAt, Instant confirmedAt,
                              Instant cancelledAt, Instant scannedAt, List<PaymentView> payments, List<RefundView> refunds) {}

    public record CancellationQuote(boolean allowed, int refundPercent, BigDecimal refundAmount, BigDecimal feeKept) {}

    @Transactional
    public SeatMap seatMap(UUID showId, UUID userId) {
        if (controls.on(Bug.SLOW_SEAT_MAP)) {
            pause(2500);
        }
        Show show = shows.findWithEventById(showId).filter(s -> s.getEvent().getStatus() == Event.Status.APPROVED)
                .orElseThrow(() -> ApiException.notFound("Show"));
        bookings.dueToExpire(showId, controls.now()).forEach(this::expire);
        Set<String> sold = Set.copyOf(bookings.soldSeats(showId));
        Map<String, String> held = holds.held(showId);
        UUID mine = userId == null ? null : bookings.findFirstByUserIdAndShowIdAndStatusOrderByCreatedAtDesc(
                userId, showId, Booking.Status.HELD).filter(b -> b.getHoldExpiresAt().isAfter(controls.now()))
                .map(Booking::getId).orElse(null);
        List<RowView> rows = new ArrayList<>();
        for (char row : SeatLayout.ROWS.toCharArray()) {
            List<SeatView> seats = new ArrayList<>();
            for (int n = 1; n <= SeatLayout.SEATS_PER_ROW; n++) {
                String code = row + "" + n;
                String owner = held.get(code);
                SeatStatus status = sold.contains(code) ? SeatStatus.SOLD
                        : owner == null ? SeatStatus.AVAILABLE
                        : mine != null && owner.equals(mine.toString()) ? SeatStatus.YOURS : SeatStatus.HELD;
                seats.add(new SeatView(code, n, status));
            }
            SeatLayout.Tier tier = SeatLayout.tier(row);
            rows.add(new RowView(String.valueOf(row), tier, show.getEvent().price(tier), seats));
        }
        return new SeatMap(showId, show.getEvent().getId(), show.getEvent().getTitle(), show.getEvent().getVenue().getName(),
                show.getStartsAt(), props.maxSeats(), mine, rows);
    }

    /** Holds the seats for one person. A new hold for the same show replaces that person's older one. */
    @Transactional
    public BookingView hold(UUID userId, UUID showId, List<String> requested) {
        List<String> seats = List.copyOf(new LinkedHashSet<>(requested.stream().map(s -> s == null ? "" : s.toUpperCase(Locale.ROOT)).toList()));
        if (seats.isEmpty()) {
            throw ApiException.bad("NO_SEATS", "Choose at least one seat.");
        }
        List<String> unknown = seats.stream().filter(s -> !SeatLayout.valid(s)).toList();
        if (!unknown.isEmpty()) {
            throw ApiException.bad("UNKNOWN_SEAT", "These seats do not exist: " + String.join(", ", unknown) + ".");
        }
        int limit = props.maxSeats() + (controls.on(Bug.SEAT_LIMIT_OFF_BY_ONE) ? 1 : 0);
        if (seats.size() > limit) {
            throw ApiException.bad("TOO_MANY_SEATS", "You can book up to " + props.maxSeats() + " seats at once.");
        }
        Show show = shows.findWithEventById(showId).filter(s -> s.getEvent().getStatus() == Event.Status.APPROVED)
                .orElseThrow(() -> ApiException.notFound("Show"));
        Instant now = controls.now();
        if (!show.getStartsAt().isAfter(now)) {
            throw ApiException.conflict("SHOW_STARTED", "This show has already started.");
        }
        bookings.dueToExpire(showId, now).forEach(this::expire);

        Booking older = bookings.activeHold(userId, showId).flatMap(bookings::lock)
                .filter(b -> b.getStatus() == Booking.Status.HELD).orElse(null);
        if (older != null && payments.existsByBookingIdAndStatus(older.getId(), Payment.Status.PENDING)) {
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "A payment for your earlier seats is still being checked.");
        }

        boolean overlap = controls.on(Bug.DOUBLE_BOOKING);
        UUID id = UUID.randomUUID();
        Duration ttl = controls.holdTtl();
        if (!overlap) {
            List<String> taken = holds.acquire(showId, seats, id, older == null ? null : older.getId(), ttl);
            if (!taken.isEmpty()) {
                throw seatsTaken(taken);
            }
        }
        try {
            // Checked after the hold, so a seat that was sold a moment ago cannot slip through.
            List<String> sold = overlap ? List.of() : bookings.soldAmong(showId, seats);
            if (!sold.isEmpty()) {
                throw seatsTaken(sold);
            }
            if (older != null) {
                older.setStatus(Booking.Status.EXPIRED);
                events.publishEvent(new BookingEvent(BookingEvent.Type.RELEASED, older.getId(), showId, older.seatCodes()));
            }
            Booking b = new Booking();
            b.setId(id);
            b.setReference(newReference());
            b.setUserId(userId);
            b.setShow(show);
            b.setStatus(Booking.Status.HELD);
            b.setCreatedAt(now);
            b.setHoldExpiresAt(now.plus(ttl));
            BigDecimal seatTotal = BigDecimal.ZERO;
            for (String code : seats) {
                SeatLayout.Tier tier = SeatLayout.tier(code.charAt(0));
                BigDecimal price = show.getEvent().price(tier);
                seatTotal = seatTotal.add(price);
                b.getSeats().add(new BookingSeat(UUID.randomUUID(), b, showId, code, tier, price, false, !overlap));
            }
            b.setSeatTotal(seatTotal);
            int charged = controls.on(Bug.FEE_CHARGED_ONCE) ? 1 : seats.size();
            b.setFee(props.feePerSeat().multiply(BigDecimal.valueOf(charged)));
            b.discount(null, BigDecimal.ZERO);
            bookings.saveAndFlush(b);
            events.publishEvent(new BookingEvent(BookingEvent.Type.HELD, id, showId, List.of()));
            return view(b);
        } catch (RuntimeException e) {
            holds.release(showId, seats, id);
            throw e;
        }
    }

    @Transactional
    public BookingView release(UUID userId, UUID bookingId) {
        Booking b = mineLocked(userId, bookingId);
        requireHeld(b);
        if (payments.existsByBookingIdAndStatus(bookingId, Payment.Status.PENDING)) {
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "A payment for these seats is still being checked.");
        }
        expire(b);
        return view(b);
    }

    @Transactional
    public BookingView applyCoupon(UUID userId, UUID bookingId, String code) {
        Booking b = mineLocked(userId, bookingId);
        requireHeld(b);
        b.discount(null, BigDecimal.ZERO);
        Coupon c = coupons.findById(code.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.bad("COUPON_INVALID", "This code is not valid. Check it and try again."));
        checkCoupon(c, b.getSeatTotal());
        b.discount(c.getCode(), c.discountOn(b.getSeatTotal()));
        return view(b);
    }

    @Transactional
    public BookingView removeCoupon(UUID userId, UUID bookingId) {
        Booking b = mineLocked(userId, bookingId);
        requireHeld(b);
        b.discount(null, BigDecimal.ZERO);
        return view(b);
    }

    void checkCoupon(Coupon c, BigDecimal seatTotal) {
        Instant now = controls.now();
        if (now.isBefore(c.getValidFrom())) {
            throw ApiException.bad("COUPON_NOT_STARTED", "This code cannot be used yet.");
        }
        if (!now.isBefore(c.getValidUntil()) && !controls.on(Bug.EXPIRED_COUPON_ACCEPTED)) {
            throw ApiException.bad("COUPON_EXPIRED", "This code has expired.");
        }
        if (seatTotal.compareTo(c.getMinTotal()) < 0) {
            throw ApiException.bad("COUPON_MIN_TOTAL", "This code needs seats worth ₹" + c.getMinTotal().toBigInteger() + " or more.");
        }
        if (c.getUsageLimit() != null && c.getUsed() >= c.getUsageLimit()) {
            throw ApiException.bad("COUPON_USED_UP", "This code has been used up.");
        }
    }

    @Transactional(readOnly = true)
    public CancellationQuote quote(UUID userId, UUID bookingId) {
        Booking b = mine(userId, bookingId);
        int percent = refundPercent(b);
        return new CancellationQuote(cancellable(b), percent, RefundPolicy.amount(b.getSeatTotal(), b.getDiscount(), percent), b.getFee());
    }

    @Transactional
    public BookingView cancel(UUID userId, UUID bookingId) {
        Booking b = mineLocked(userId, bookingId);
        if (!cancellable(b)) {
            throw ApiException.conflict("CANNOT_CANCEL", b.getStatus() != Booking.Status.CONFIRMED
                    ? "Only a confirmed booking can be cancelled."
                    : "This ticket has been used or the show has started, so it cannot be cancelled.");
        }
        Instant now = controls.now();
        BigDecimal amount = RefundPolicy.amount(b.getSeatTotal(), b.getDiscount(), refundPercent(b));
        b.setStatus(Booking.Status.CANCELLED);
        b.setCancelledAt(now);
        if (!controls.on(Bug.CANCEL_KEEPS_SEATS)) {
            b.getSeats().forEach(s -> s.setActive(false));
        }
        if (amount.signum() > 0) {
            UUID paymentId = payments.findByBookingIdOrderByCreatedAt(bookingId).stream()
                    .filter(p -> p.getStatus() == Payment.Status.SUCCESS).findFirst().map(Payment::getId).orElse(null);
            refunds.save(new Refund(UUID.randomUUID(), bookingId, paymentId, amount, Refund.Reason.CANCELLED,
                    Refund.Status.PENDING, now.plusSeconds(5), now, null));
        }
        events.publishEvent(new BookingEvent(BookingEvent.Type.CANCELLED, bookingId, b.getShow().getId(), List.of()));
        return view(b);
    }

    @Transactional(readOnly = true)
    public BookingView get(UUID userId, UUID bookingId) {
        return view(mine(userId, bookingId));
    }

    @Transactional(readOnly = true)
    public com.ticketbooking.event.EventQueries.Page<BookingView> list(UUID userId, int page, int size) {
        var found = bookings.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        return com.ticketbooking.event.EventQueries.Page.of(found.map(this::view).getContent(), page, size, found.getTotalElements());
    }

    /** Called with the booking row locked. Turns a held booking into a paid one. */
    void confirm(Booking b) {
        b.setStatus(Booking.Status.CONFIRMED);
        b.setConfirmedAt(controls.now());
        b.setTicketCode(b.getReference() + "." + Signer.hmac(props.ticketSecret(), b.getReference()).substring(0, 24));
        b.getSeats().forEach(s -> s.setActive(true));
        bookings.flush();
        events.publishEvent(new BookingEvent(BookingEvent.Type.CONFIRMED, b.getId(), b.getShow().getId(), b.seatCodes()));
    }

    @Transactional
    public void expire(UUID bookingId) {
        bookings.lock(bookingId).filter(b -> b.getStatus() == Booking.Status.HELD)
                .filter(b -> !b.getHoldExpiresAt().isAfter(controls.now())).ifPresent(this::expire);
    }

    private void expire(Booking b) {
        b.setStatus(Booking.Status.EXPIRED);
        // Straight away too, so that a hold made in this same transaction can take the seats.
        holds.release(b.getShow().getId(), b.seatCodes(), b.getId());
        events.publishEvent(new BookingEvent(BookingEvent.Type.RELEASED, b.getId(), b.getShow().getId(), b.seatCodes()));
    }

    void requireHeld(Booking b) {
        if (b.getStatus() == Booking.Status.CONFIRMED) {
            throw ApiException.conflict("ALREADY_PAID", "This booking is already paid.");
        }
        if (b.getStatus() != Booking.Status.HELD || !b.getHoldExpiresAt().isAfter(controls.now())) {
            throw new ApiException(HttpStatus.GONE, "HOLD_EXPIRED", "Time is up and your seats were released. Choose seats again.");
        }
    }

    /** Someone else's booking looks exactly like one that does not exist. */
    Booking mineLocked(UUID userId, UUID bookingId) {
        return bookings.lock(bookingId).filter(b -> b.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
    }

    private Booking mine(UUID userId, UUID bookingId) {
        return bookings.findById(bookingId).filter(b -> b.getUserId().equals(userId) || controls.on(Bug.READ_OTHERS_BOOKING))
                .orElseThrow(() -> ApiException.notFound("Booking"));
    }

    private boolean cancellable(Booking b) {
        return b.getStatus() == Booking.Status.CONFIRMED && b.getScannedAt() == null
                && b.getShow().getStartsAt().isAfter(controls.now());
    }

    private int refundPercent(Booking b) {
        int percent = RefundPolicy.percent(controls.now(), b.getShow().getStartsAt());
        return percent == 50 && controls.on(Bug.FULL_REFUND_INSIDE_24H) ? 100 : percent;
    }

    BookingView view(Booking b) {
        Show show = b.getShow();
        Event e = show.getEvent();
        long left = b.getStatus() == Booking.Status.HELD
                ? Math.max(0, Duration.between(controls.now(), b.getHoldExpiresAt()).toSeconds()) : 0;
        return new BookingView(b.getId(), b.getReference(), b.getStatus(), show.getId(), e.getId(), e.getTitle(), e.getCategory(),
                e.getVenue().getName(), e.getVenue().getAddress(), e.getVenue().getCity(), show.getStartsAt(),
                b.getSeats().stream().map(s -> new BookedSeat(s.getSeatCode(), s.getTier(), s.getPrice())).toList(),
                b.getSeatTotal(), b.getDiscount(), b.getCouponCode(), b.getFee(), b.getTotal(), left,
                b.getStatus() == Booking.Status.CONFIRMED ? b.getTicketCode() : null,
                b.getCreatedAt(), b.getConfirmedAt(), b.getCancelledAt(), b.getScannedAt(),
                payments.findByBookingIdOrderByCreatedAt(b.getId()).stream().map(PaymentView::of).toList(),
                refunds.findByBookingIdOrderByCreatedAt(b.getId()).stream()
                        .map(r -> new RefundView(r.getAmount(), r.getReason(), r.getStatus())).toList());
    }

    private String newReference() {
        while (true) {
            StringBuilder s = new StringBuilder("TKT-");
            for (int i = 0; i < 6; i++) {
                s.append(REFERENCE_CHARS.charAt(RANDOM.nextInt(REFERENCE_CHARS.length())));
            }
            if (!bookings.existsByReference(s.toString())) {
                return s.toString();
            }
        }
    }

    private static ApiException seatsTaken(List<String> seats) {
        return ApiException.conflict("SEATS_TAKEN", "Someone else has just taken " + String.join(", ", seats) + ". Choose other seats.");
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
