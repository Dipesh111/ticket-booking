package com.ticketbooking.staff;

import com.ticketbooking.booking.Coupon;
import com.ticketbooking.booking.CouponRepository;
import com.ticketbooking.common.ApiException;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.EventQueries;
import com.ticketbooking.event.EventRepositories;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
class AdminController {
    private final EventRepositories.Events events;
    private final CouponRepository coupons;
    private final JdbcClient db;

    record Summary(int confirmed, int held, int expired, int cancelled, int refunded,
                   BigDecimal paid, BigDecimal refundsSent, BigDecimal refundsPending, BigDecimal net) {}

    record PendingEvent(UUID id, String title, Event.Category category, String description, String venue, String city,
                        BigDecimal pricePremium, BigDecimal priceGold, BigDecimal priceSilver, Instant createdAt) {
        static PendingEvent of(Event e) {
            return new PendingEvent(e.getId(), e.getTitle(), e.getCategory(), e.getDescription(), e.getVenue().getName(),
                    e.getVenue().getCity(), e.getPricePremium(), e.getPriceGold(), e.getPriceSilver(), e.getCreatedAt());
        }
    }

    record ReviewRequest(@NotNull(message = "Choose approve or reject.") Boolean approve,
                         @Size(max = 300, message = "Use 300 characters or fewer.") String note) {}

    record BookingRow(UUID id, String reference, String status, String email, String eventTitle, Instant startsAt, String seats,
                      BigDecimal total, Instant createdAt) {}

    record CouponRequest(
            @NotNull @Pattern(regexp = "[A-Z0-9]{3,20}", message = "Use 3 to 20 capital letters or numbers.") String code,
            @NotNull(message = "Choose percent or flat.") Coupon.Kind kind,
            @NotNull(message = "Enter an amount.") @DecimalMin(value = "1", message = "Use 1 or more.") BigDecimal amount,
            @DecimalMin(value = "1", message = "Use 1 or more.") BigDecimal maxDiscount,
            @DecimalMin(value = "0", message = "Use 0 or more.") BigDecimal minTotal,
            @NotNull(message = "Enter a start.") Instant validFrom, @NotNull(message = "Enter an end.") Instant validUntil,
            @Min(value = 1, message = "Use 1 or more.") Integer usageLimit) {}

    @GetMapping("/summary")
    Summary summary() {
        return db.sql("""
                select count(*) filter (where status = 'CONFIRMED') confirmed, count(*) filter (where status = 'HELD') held,
                  count(*) filter (where status = 'EXPIRED') expired, count(*) filter (where status = 'CANCELLED') cancelled,
                  count(*) filter (where status = 'REFUNDED') refunded,
                  (select coalesce(sum(amount), 0) from payments where status = 'SUCCESS') paid,
                  (select coalesce(sum(amount), 0) from refunds where status = 'COMPLETED') sent,
                  (select coalesce(sum(amount), 0) from refunds where status = 'PENDING') pending
                from bookings""").query((rs, n) -> {
            BigDecimal paid = rs.getBigDecimal("paid");
            BigDecimal sent = rs.getBigDecimal("sent");
            BigDecimal pending = rs.getBigDecimal("pending");
            return new Summary(rs.getInt("confirmed"), rs.getInt("held"), rs.getInt("expired"), rs.getInt("cancelled"),
                    rs.getInt("refunded"), paid, sent, pending, paid.subtract(sent).subtract(pending));
        }).single();
    }

    @GetMapping("/events/pending")
    @Transactional(readOnly = true)
    List<PendingEvent> pending() {
        return events.findByStatusOrderByCreatedAtAsc(Event.Status.PENDING).stream().map(PendingEvent::of).toList();
    }

    @PostMapping("/events/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest r) {
        Event e = events.findById(id).orElseThrow(() -> ApiException.notFound("Event"));
        if (e.getStatus() != Event.Status.PENDING) {
            throw ApiException.conflict("ALREADY_REVIEWED", "This event has already been reviewed.");
        }
        if (!r.approve() && (r.note() == null || r.note().isBlank())) {
            throw ApiException.bad("REASON_NEEDED", "Write a reason before you reject this event.");
        }
        e.setStatus(r.approve() ? Event.Status.APPROVED : Event.Status.REJECTED);
        e.setReviewNote(r.note() == null || r.note().isBlank() ? null : r.note().trim());
    }

    @GetMapping("/bookings")
    EventQueries.Page<BookingRow> bookings(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 100) {
            throw ApiException.bad("BAD_PAGE", "Use a page from 0 to 10000 and a size from 1 to 100.");
        }
        String like = "%" + q.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String from = " from bookings b join users u on u.id = b.user_id join shows s on s.id = b.show_id"
                + " join events e on e.id = s.event_id where lower(b.reference) like :q or u.email like :q";
        long total = db.sql("select count(*)" + from).param("q", like).query(Long.class).single();
        List<BookingRow> rows = db.sql("select b.*, u.email, e.title, s.starts_at, (select string_agg(x.seat_code, ', ' order by x.seat_code)"
                        + " from booking_seats x where x.booking_id = b.id) seats" + from
                        + " order by b.created_at desc, b.id limit :limit offset :offset")
                .param("q", like).param("limit", size).param("offset", (long) page * size)
                .query((rs, n) -> new BookingRow(rs.getObject("id", UUID.class), rs.getString("reference"), rs.getString("status"),
                        rs.getString("email"), rs.getString("title"), EventQueries.instant(rs, "starts_at"), rs.getString("seats"),
                        rs.getBigDecimal("total"), EventQueries.instant(rs, "created_at"))).list();
        return EventQueries.Page.of(rows, page, size, total);
    }

    @GetMapping("/coupons")
    List<Coupon> coupons() {
        return coupons.findAll(org.springframework.data.domain.Sort.by("code"));
    }

    @PostMapping("/coupons")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Coupon create(@Valid @RequestBody CouponRequest r) {
        if (coupons.existsById(r.code())) {
            throw ApiException.conflict("COUPON_EXISTS", "A coupon with this code already exists.");
        }
        if (r.kind() == Coupon.Kind.PERCENT && r.amount().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.bad("BAD_PERCENT", "A percentage cannot be more than 100.");
        }
        if (!r.validUntil().isAfter(r.validFrom())) {
            throw ApiException.bad("BAD_DATES", "The end must be after the start.");
        }
        return coupons.save(new Coupon(r.code(), r.kind(), r.amount(), r.maxDiscount(),
                r.minTotal() == null ? BigDecimal.ZERO : r.minTotal(), r.validFrom(), r.validUntil(), r.usageLimit(), 0));
    }
}
