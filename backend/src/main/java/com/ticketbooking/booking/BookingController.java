package com.ticketbooking.booking;

import com.ticketbooking.booking.BookingService.BookingView;
import com.ticketbooking.booking.BookingService.PaymentView;
import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.common.Signer;
import com.ticketbooking.event.EventQueries;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Bookings")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class BookingController {
    private final BookingService bookings;
    private final PaymentService payments;
    private final Tickets tickets;
    private final AppProperties props;

    record HoldRequest(@NotNull(message = "Choose a show.") UUID showId,
                       @NotNull(message = "Choose at least one seat.") @Size(max = 20, message = "Too many seats.") List<String> seats) {}

    record CouponRequest(@NotBlank(message = "Enter a code first.") @Size(max = 20, message = "This code is too long.") String code) {}

    record PayRequest(@NotNull(message = "Choose how to pay.") Payment.Method method, Payment.Simulate simulate) {}

    record WebhookRequest(@NotBlank String gatewayRef, @NotNull Payment.Status status) {}

    @GetMapping("/shows/{showId}/seats")
    BookingService.SeatMap seats(@PathVariable UUID showId, @AuthenticationPrincipal Jwt jwt) {
        return bookings.seatMap(showId, jwt == null ? null : user(jwt));
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    BookingView hold(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody HoldRequest r) {
        return bookings.hold(user(jwt), r.showId(), r.seats());
    }

    @GetMapping("/bookings")
    EventQueries.Page<BookingView> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw ApiException.bad("BAD_PAGE", "Use a page of 0 or more and a size from 1 to 50.");
        }
        return bookings.list(user(jwt), page, size);
    }

    @GetMapping("/bookings/{id}")
    BookingView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bookings.get(user(jwt), id);
    }

    @PostMapping("/bookings/{id}/release")
    BookingView release(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bookings.release(user(jwt), id);
    }

    @PostMapping("/bookings/{id}/coupon")
    BookingView coupon(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody CouponRequest r) {
        return bookings.applyCoupon(user(jwt), id, r.code());
    }

    @DeleteMapping("/bookings/{id}/coupon")
    BookingView removeCoupon(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bookings.removeCoupon(user(jwt), id);
    }

    /** 200 when paid, 202 when the payment service has not answered yet, 402 when it was declined. */
    @PostMapping("/bookings/{id}/payments")
    ResponseEntity<PaymentView> pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                    @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PayRequest r) {
        if (key.isBlank() || key.length() > 80) {
            throw ApiException.bad("BAD_IDEMPOTENCY_KEY", "Send an Idempotency-Key of 1 to 80 characters.");
        }
        PaymentView p = payments.pay(user(jwt), id, key, r.method(), r.simulate());
        HttpStatus status = switch (p.status()) {
            case SUCCESS -> HttpStatus.OK;
            case PENDING -> HttpStatus.ACCEPTED;
            case FAILED -> HttpStatus.PAYMENT_REQUIRED;
        };
        return ResponseEntity.status(status).body(p);
    }

    /** For the payment service. X-Signature is the hex HMAC-SHA256 of "gatewayRef:status" with the webhook secret. */
    @SecurityRequirements
    @PostMapping("/payments/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(@RequestHeader(value = "X-Signature", required = false) String signature, @Valid @RequestBody WebhookRequest r) {
        if (!Signer.same(Signer.hmac(props.webhookSecret(), r.gatewayRef() + ":" + r.status()), signature)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_SIGNATURE", "The signature is missing or wrong.");
        }
        if (r.status() == Payment.Status.PENDING) {
            throw ApiException.bad("BAD_STATUS", "Send SUCCESS or FAILED.");
        }
        payments.callback(r.gatewayRef(), r.status());
    }

    @GetMapping("/bookings/{id}/cancellation")
    BookingService.CancellationQuote quote(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bookings.quote(user(jwt), id);
    }

    @PostMapping("/bookings/{id}/cancel")
    BookingView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bookings.cancel(user(jwt), id);
    }

    @GetMapping(value = "/bookings/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> qr(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(tickets.qr(bookings.get(user(jwt), id)));
    }

    @GetMapping(value = "/bookings/{id}/ticket", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> ticket(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        BookingView b = bookings.get(user(jwt), id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ticket-" + b.reference() + ".pdf\"")
                .body(tickets.pdf(b));
    }

    private static UUID user(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
