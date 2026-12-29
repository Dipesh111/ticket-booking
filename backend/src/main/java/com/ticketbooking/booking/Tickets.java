package com.ticketbooking.booking;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.ticketbooking.booking.BookingService.BookingView;
import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

/** Draws the QR code and the PDF ticket. */
@Component
@RequiredArgsConstructor
public class Tickets {
    private final AppProperties props;

    public byte[] qr(BookingView b) {
        if (b.ticketCode() == null) {
            throw ApiException.conflict("NO_TICKET", "Only a confirmed booking has a ticket.");
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            MatrixToImageWriter.writeToStream(new QRCodeWriter().encode(b.ticketCode(), BarcodeFormat.QR_CODE, 320, 320,
                    Map.of(EncodeHintType.MARGIN, 1)), "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("Could not draw the QR code", e);
        }
    }

    public byte[] pdf(BookingView b) {
        byte[] qr = qr(b);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A5, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, out);
        doc.open();
        doc.addTitle("Ticket " + b.reference());
        doc.add(new Paragraph("Ticket Booking", new Font(Font.HELVETICA, 14, Font.BOLD)));
        doc.add(new Paragraph(b.eventTitle(), new Font(Font.HELVETICA, 24, Font.BOLD)));
        Font body = new Font(Font.HELVETICA, 12);
        doc.add(new Paragraph(when(b), body));
        doc.add(new Paragraph(b.venue() + ", " + b.address() + ", " + b.city(), body));
        doc.add(new Paragraph("Seats: " + b.seats().stream().map(BookingService.BookedSeat::code).collect(Collectors.joining(", ")), body));
        doc.add(new Paragraph("Paid: Rs " + b.total().toPlainString(), body));
        doc.add(new Paragraph("Booking ID: " + b.reference(), new Font(Font.HELVETICA, 14, Font.BOLD)));
        try {
            Image image = Image.getInstance(qr);
            image.scaleToFit(200, 200);
            image.setSpacingBefore(16);
            doc.add(image);
        } catch (IOException e) {
            throw new IllegalStateException("Could not add the QR code", e);
        }
        doc.add(new Paragraph("Show this code at the gate. It works once.", body));
        doc.close();
        return out.toByteArray();
    }

    public String when(BookingView b) {
        return DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", Locale.ENGLISH).withZone(props.zone()).format(b.startsAt());
    }
}
