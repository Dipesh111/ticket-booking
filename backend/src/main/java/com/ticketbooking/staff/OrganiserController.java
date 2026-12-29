package com.ticketbooking.staff;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.event.Event;
import com.ticketbooking.event.EventQueries;
import com.ticketbooking.event.EventRepositories;
import com.ticketbooking.event.SeatLayout;
import com.ticketbooking.event.Show;
import com.ticketbooking.event.Venue;
import com.ticketbooking.testing.TestControls;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Organiser")
@RestController
@RequestMapping("/api/v1/organiser")
@RequiredArgsConstructor
class OrganiserController {
    private final EventRepositories.Events events;
    private final EventRepositories.Shows shows;
    private final EventRepositories.Venues venues;
    private final JdbcClient db;
    private final TestControls controls;

    record EventRequest(
            @NotBlank(message = "Enter a title.") @Size(max = 120, message = "Use 120 characters or fewer.") String title,
            @NotNull(message = "Choose a category.") Event.Category category,
            @NotBlank(message = "Enter a language.") @Size(max = 60, message = "Use 60 characters or fewer.") String language,
            @NotBlank(message = "Describe the event.") @Size(max = 2000, message = "Use 2000 characters or fewer.") String description,
            @NotNull(message = "Enter the length.") @Min(value = 15, message = "Use 15 to 600 minutes.") @Max(value = 600, message = "Use 15 to 600 minutes.") Integer durationMinutes,
            @NotNull(message = "Enter an age.") @Min(value = 0, message = "Use an age from 0 to 21.") @Max(value = 21, message = "Use an age from 0 to 21.") Integer minAge,
            @Price BigDecimal pricePremium, @Price BigDecimal priceGold, @Price BigDecimal priceSilver,
            @NotNull(message = "Choose a venue.") UUID venueId,
            @NotNull(message = "Add at least one show.") @Size(min = 1, max = 20, message = "Add 1 to 20 shows.") List<@NotNull Instant> showTimes) {}

    @jakarta.validation.Constraint(validatedBy = {})
    @NotNull(message = "Enter a price.")
    @DecimalMin(value = "1", message = "Use a price from ₹1 to ₹1,00,000.")
    @DecimalMax(value = "100000", message = "Use a price from ₹1 to ₹1,00,000.")
    @Digits(integer = 6, fraction = 2, message = "Use up to 2 decimal places.")
    @java.lang.annotation.Target({java.lang.annotation.ElementType.FIELD, java.lang.annotation.ElementType.PARAMETER,
            java.lang.annotation.ElementType.RECORD_COMPONENT})
    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @interface Price {
        String message() default "";

        Class<?>[] groups() default {};

        Class<? extends jakarta.validation.Payload>[] payload() default {};
    }

    record ShowSales(UUID showId, Instant startsAt, int seatsSold, int capacity, BigDecimal revenue, BigDecimal refunded) {}

    record MyEvent(UUID id, String title, Event.Category category, Event.Status status, String reviewNote, String venue,
                   String city, List<ShowSales> shows) {}

    @GetMapping("/venues")
    List<Venue> venues() {
        return venues.findAllByOrderByCityAscNameAsc();
    }

    @GetMapping("/events")
    @Transactional(readOnly = true)
    List<MyEvent> mine(@AuthenticationPrincipal Jwt jwt) {
        return events.findByOrganiserIdOrderByCreatedAtDesc(UUID.fromString(jwt.getSubject())).stream().map(this::view).toList();
    }

    /** A new event waits for an admin before customers can see it. */
    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    MyEvent create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EventRequest r) {
        Instant now = controls.now();
        if (r.showTimes().stream().anyMatch(t -> !t.isAfter(now))) {
            throw ApiException.bad("SHOW_IN_PAST", "Every show must start in the future.");
        }
        if (r.showTimes().stream().distinct().count() != r.showTimes().size()) {
            throw ApiException.bad("DUPLICATE_SHOW", "Two shows have the same start time.");
        }
        if (r.pricePremium().compareTo(r.priceGold()) < 0 || r.priceGold().compareTo(r.priceSilver()) < 0) {
            throw ApiException.bad("PRICE_ORDER", "Premium must cost at least as much as Gold, and Gold at least as much as Silver.");
        }
        Event e = new Event();
        e.setId(UUID.randomUUID());
        e.setTitle(r.title().trim());
        e.setCategory(r.category());
        e.setLanguage(r.language().trim());
        e.setDescription(r.description().trim());
        e.setDurationMinutes(r.durationMinutes());
        e.setMinAge(r.minAge());
        e.setPricePremium(r.pricePremium());
        e.setPriceGold(r.priceGold());
        e.setPriceSilver(r.priceSilver());
        e.setVenue(venues.findById(r.venueId()).orElseThrow(() -> ApiException.notFound("Venue")));
        e.setOrganiserId(UUID.fromString(jwt.getSubject()));
        e.setStatus(Event.Status.PENDING);
        e.setCreatedAt(now);
        events.save(e);
        r.showTimes().forEach(t -> shows.save(new Show(UUID.randomUUID(), e, t)));
        shows.flush();
        return view(e);
    }

    private MyEvent view(Event e) {
        List<ShowSales> sales = db.sql("""
                        select s.id, s.starts_at,
                          (select count(*) from booking_seats x where x.show_id = s.id and x.active) sold,
                          (select coalesce(sum(b.seat_total - b.discount), 0) from bookings b
                            where b.show_id = s.id and b.status in ('CONFIRMED','CANCELLED','REFUNDED')) revenue,
                          (select coalesce(sum(r.amount), 0) from refunds r join bookings b on b.id = r.booking_id
                            where b.show_id = s.id and r.reason = 'CANCELLED') refunded
                        from shows s where s.event_id = :id order by s.starts_at""").param("id", e.getId())
                .query((rs, n) -> new ShowSales(rs.getObject("id", UUID.class), EventQueries.instant(rs, "starts_at"),
                        rs.getInt("sold"), SeatLayout.CAPACITY, rs.getBigDecimal("revenue"), rs.getBigDecimal("refunded"))).list();
        return new MyEvent(e.getId(), e.getTitle(), e.getCategory(), e.getStatus(), e.getReviewNote(), e.getVenue().getName(),
                e.getVenue().getCity(), sales);
    }
}
