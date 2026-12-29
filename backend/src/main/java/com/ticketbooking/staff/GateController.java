package com.ticketbooking.staff;

import com.ticketbooking.booking.Booking;
import com.ticketbooking.booking.BookingRepository;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.Signer;
import com.ticketbooking.event.EventQueries;
import com.ticketbooking.testing.Bug;
import com.ticketbooking.testing.TestControls;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Gate")
@RestController
@RequestMapping("/api/v1/gate")
@RequiredArgsConstructor
class GateController {
    private final BookingRepository bookings;
    private final AppProperties props;
    private final TestControls controls;
    private final JdbcClient db;

    enum Result { VALID, ALREADY_USED, CANCELLED, WRONG_SHOW, NOT_VALID }

    record ScanRequest(@NotNull(message = "Choose a show.") UUID showId,
                       @NotBlank(message = "Enter or scan a ticket code.") @Size(max = 80, message = "This code is too long.") String code) {}

    record ScanResponse(Result result, String message, String reference, List<String> seats, Instant firstScannedAt) {}

    record GateShow(UUID id, String title, String venue, Instant startsAt) {}

    @GetMapping("/shows")
    List<GateShow> shows() {
        return db.sql("select s.id, e.title, v.name, s.starts_at from shows s join events e on e.id = s.event_id"
                        + " join venues v on v.id = e.venue_id where e.status = 'APPROVED' and s.starts_at > :from"
                        + " order by s.starts_at, e.title limit 200")
                .param("from", EventQueries.at(controls.now().minusSeconds(6 * 3600)))
                .query((rs, n) -> new GateShow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        EventQueries.instant(rs, "starts_at"))).list();
    }

    /** Always answers 200: a refused ticket is a normal result, not an error. */
    @PostMapping("/scan")
    @Transactional
    ScanResponse scan(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ScanRequest r) {
        if (db.sql("select count(*) from shows where id = :id").param("id", r.showId()).query(Integer.class).single() == 0) {
            throw ApiException.notFound("Show");
        }
        String code = r.code().trim();
        String reference = code.contains(".") ? code.substring(0, code.indexOf('.')) : "";
        boolean genuine = Signer.same(reference + "." + Signer.hmac(props.ticketSecret(), reference).substring(0, 24), code);
        // The row lock means that two gates scanning one ticket at the same moment cannot both let it in.
        Booking b = genuine ? bookings.lockByReference(reference).orElse(null) : null;
        ScanResponse answer = decide(b, r.showId());
        db.sql("insert into ticket_scans (id, booking_id, show_id, scanned_by, result, scanned_at) values (:id, :b, :s, :u, :r, :t)")
                .param("id", UUID.randomUUID()).param("b", b == null ? null : b.getId(), java.sql.Types.OTHER).param("s", r.showId())
                .param("u", UUID.fromString(jwt.getSubject())).param("r", answer.result().name())
                .param("t", EventQueries.at(controls.now())).update();
        return answer;
    }

    private ScanResponse decide(Booking b, UUID showId) {
        if (b == null) {
            return new ScanResponse(Result.NOT_VALID, "This is not a genuine ticket. Do not let them in.", null, List.of(), null);
        }
        if (!b.getShow().getId().equals(showId)) {
            return answer(Result.WRONG_SHOW, "This ticket is for another show.", b);
        }
        if (b.getStatus() != Booking.Status.CONFIRMED) {
            return answer(Result.CANCELLED, "This booking was cancelled. Send the guest to the box office.", b);
        }
        if (b.getScannedAt() != null && !controls.on(Bug.TICKET_REUSE_ALLOWED)) {
            return answer(Result.ALREADY_USED, "This ticket has already been used. Do not let them in.", b);
        }
        b.setScannedAt(controls.now());
        int people = b.getSeats().size();
        return answer(Result.VALID, "Valid ticket for " + people + (people == 1 ? " person." : " people."), b);
    }

    private ScanResponse answer(Result result, String message, Booking b) {
        return new ScanResponse(result, message, b.getReference(), b.seatCodes(), b.getScannedAt());
    }
}
