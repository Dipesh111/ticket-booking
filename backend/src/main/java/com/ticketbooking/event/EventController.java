package com.ticketbooking.event;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Events")
@SecurityRequirements
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class EventController {
    private final EventQueries events;
    private final AppProperties props;

    record PublicConfig(boolean testMode, int maxSeats, BigDecimal feePerSeat, String timeZone) {}

    @GetMapping("/config")
    PublicConfig config() {
        return new PublicConfig(props.testMode(), props.maxSeats(), props.feePerSeat(), props.zone().getId());
    }

    @GetMapping("/events")
    EventQueries.Page<EventQueries.EventCard> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Event.Category category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "DATE") EventQueries.Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "8") int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 50) {
            throw ApiException.bad("BAD_PAGE", "Use a page from 0 to 10000 and a size from 1 to 50.");
        }
        return events.search(q, city, category, date, sort, page, size);
    }

    @GetMapping("/events/{id}")
    EventQueries.EventDetail detail(@PathVariable UUID id) {
        return events.detail(id);
    }

    @GetMapping("/cities")
    List<String> cities() {
        return events.cities();
    }
}
