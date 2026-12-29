package com.ticketbooking.booking;

import com.ticketbooking.account.UserRepository;
import com.ticketbooking.booking.BookingService.BookingView;
import com.ticketbooking.common.AppProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends emails after the booking is saved, in the background. A mail problem never undoes a booking. */
@Slf4j
@Component
@RequiredArgsConstructor
class BookingEmails {
    private final JavaMailSender mail;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final BookingService service;
    private final Tickets tickets;
    private final AppProperties props;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(BookingEvent e) {
        if (e.type() != BookingEvent.Type.CONFIRMED && e.type() != BookingEvent.Type.CANCELLED
                && e.type() != BookingEvent.Type.REFUNDED) {
            return;
        }
        try {
            UUID owner = bookings.findById(e.bookingId()).orElseThrow().getUserId();
            BookingView b = service.get(owner, e.bookingId());
            String to = users.findById(owner).orElseThrow().getEmail();
            MimeMessage message = mail.createMimeMessage();
            MimeMessageHelper m = new MimeMessageHelper(message, true, "UTF-8");
            m.setFrom(props.mailFrom());
            m.setTo(to);
            String seats = b.seats().stream().map(BookingService.BookedSeat::code).collect(Collectors.joining(", "));
            String show = b.eventTitle() + "\n" + tickets.when(b) + "\n" + b.venue() + ", " + b.city() + "\nSeats " + seats;
            switch (e.type()) {
                case CONFIRMED -> {
                    m.setSubject("Your tickets: " + b.eventTitle() + " (" + b.reference() + ")");
                    m.setText("Your seats are booked.\n\n" + show + "\nPaid ₹" + b.total()
                            + "\n\nThe ticket is attached. Show its code at the gate.");
                    if (b.ticketCode() != null) {
                        m.addAttachment("ticket-" + b.reference() + ".pdf", new ByteArrayResource(tickets.pdf(b)));
                    }
                }
                case CANCELLED -> {
                    m.setSubject("Booking cancelled: " + b.reference());
                    m.setText("Your booking is cancelled.\n\n" + show + "\n\n" + (b.refunds().isEmpty()
                            ? "No refund is due for this booking." : "We will refund ₹" + b.refunds().getFirst().amount() + "."));
                }
                default -> {
                    m.setSubject("Refund sent: " + b.reference());
                    m.setText("We sent your refund of ₹" + b.refunds().getLast().amount() + ".\n\n" + show);
                }
            }
            mail.send(message);
        } catch (MailException | MessagingException ex) {
            log.warn("Could not send the {} email for booking {}: {}", e.type(), e.bookingId(), ex.getMessage());
        }
    }
}
