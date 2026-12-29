package com.ticketbooking.testing;

import com.ticketbooking.account.User;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.common.Signer;
import com.ticketbooking.event.EventQueries;
import com.ticketbooking.event.SeatLayout;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sample data for test mode. Ids are the same after every reset, and dates count from the day of the reset.
 * Outside test mode this class only creates the first admin, if ADMIN_EMAIL and ADMIN_PASSWORD are set.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SampleData implements ApplicationRunner {
    private static final String PASSWORD = "Password@123";
    private static final int RESET_ATTEMPTS = 20;

    private final JdbcClient db;
    private final AppProperties props;
    private final PasswordEncoder passwords;
    private final TestControls controls;
    private final StringRedisTemplate redis;
    private final TransactionTemplate tx;

    @Override
    public void run(ApplicationArguments args) {
        boolean empty = db.sql("select count(*) from users").query(Integer.class).single() == 0;
        if (!empty) {
            return;
        }
        if (props.testMode()) {
            reset();
        } else if (!props.adminEmail().isBlank() && !props.adminPassword().isBlank()) {
            user(UUID.randomUUID(), props.adminEmail().trim().toLowerCase(), "Admin", null, User.Role.ADMIN,
                    passwords.encode(props.adminPassword()), Instant.now());
            log.info("Created the first admin account");
        }
    }

    public synchronized void reset() {
        if (!props.testMode()) {
            throw new IllegalStateException("Sample data is only for test mode");
        }
        controls.clear();
        reload();
        try (var keys = redis.scan(ScanOptions.scanOptions().match("ticketbooking:hold:*").count(500).build())) {
            List<String> found = new ArrayList<>();
            keys.forEachRemaining(found::add);
            if (!found.isEmpty()) {
                redis.delete(found);
            }
        }
        log.info("Sample data loaded");
    }

    /**
     * Emails and background jobs may still be reading the tables, and truncate would deadlock with them.
     * So it gives up quickly, which lets them finish, and then tries again.
     */
    private void reload() {
        for (int attempt = 1; ; attempt++) {
            try {
                tx.executeWithoutResult(s -> {
                    // Shorter than PostgreSQL's deadlock check (1 second), so the other side is never the one cancelled.
                    db.sql("set local lock_timeout = '250ms'").update();
                    db.sql("truncate ticket_scans, refunds, payments, booking_seats, bookings, coupons, shows, events, venues, users").update();
                    fill();
                });
                return;
            } catch (DataAccessException e) {
                if (!tablesInUse(e) || attempt == RESET_ATTEMPTS) {
                    throw e;
                }
                log.info("The tables are in use, so the reset will be tried again");
                LockSupport.parkNanos(Duration.ofMillis(50).toNanos());
            }
        }
    }

    /** Spring has no exception of its own for a lock timeout, so this looks at the PostgreSQL code. */
    private static boolean tablesInUse(DataAccessException e) {
        return e.getMostSpecificCause() instanceof SQLException sql
                && ("55P03".equals(sql.getSQLState()) || "40P01".equals(sql.getSQLState()));
    }

    private void fill() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        String hash = passwords.encode(PASSWORD);
        UUID asha = id("user-asha");
        UUID boxOffice = id("user-boxoffice");
        UUID organiser = id("user-organiser");
        user(asha, "asha@example.com", "Asha Menon", "9876543210", User.Role.CUSTOMER, hash, now);
        user(id("user-ravi"), "ravi@example.com", "Ravi Shah", "9876543211", User.Role.CUSTOMER, hash, now);
        user(boxOffice, "boxoffice@example.com", "Box Office", null, User.Role.CUSTOMER, hash, now);
        user(organiser, "organiser@example.com", "Omkar Events", null, User.Role.ORGANISER, hash, now);
        user(id("user-organiser2"), "organiser2@example.com", "Second Stage", null, User.Role.ORGANISER, hash, now);
        user(id("user-gate"), "gate@example.com", "Gita at the gate", null, User.Role.GATE, hash, now);
        user(id("user-admin"), "admin@example.com", "Admin", null, User.Role.ADMIN, hash, now);

        venue("harbour", "Harbour Hall", "Ballard Estate", "Mumbai");
        venue("backroom", "The Back Room", "Bandra West", "Mumbai");
        venue("lantern", "Lantern Theatre", "Matunga", "Mumbai");
        venue("seaface", "Seaface Ground", "Worli", "Mumbai");
        venue("deccan", "Deccan Stage", "Shivajinagar", "Pune");
        venue("cubbon", "Cubbon Arena", "Cubbon Road", "Bengaluru");
        venue("marina", "Marina Hall", "Mylapore", "Chennai");

        event("raga", "Monsoon Raga Live", "MUSIC", "Hindi and instrumental", "An evening of rain ragas for sitar and tabla, joined after the interval by a twelve-piece string section. Doors open 45 minutes before the show.", 150, 5, 1500, 900, 500, "harbour", organiser, "APPROVED", now);
        event("train", "Local Train Jokes", "COMEDY", "Hindi and English", "Stand-up about commuting, offices and mothers-in-law, from three comics who met on the 8:12 fast.", 90, 16, 999, 699, 399, "backroom", organiser, "APPROVED", now);
        event("chair", "The Empty Chair", "THEATRE", "Marathi", "A family sets one extra place at dinner every night. Tonight somebody sits down. A play in two acts.", 120, 12, 1400, 950, 650, "lantern", organiser, "APPROVED", now);
        event("cricket", "City Cricket Final", "SPORTS", "English", "The two best club sides of the season play twenty overs each under lights.", 240, 0, 2000, 1200, 600, "seaface", organiser, "APPROVED", now);
        event("dhol", "Dhol Night Pune", "MUSIC", "Marathi", "Forty dhol players, one stage and no chairs left still.", 120, 0, 1200, 800, 450, "deccan", organiser, "APPROVED", now);
        event("silent", "Silent Letters", "THEATRE", "English", "Two strangers write to the wrong address for thirty years.", 100, 12, 1100, 750, 500, "deccan", organiser, "APPROVED", now);
        event("code", "Ctrl Alt Laugh", "COMEDY", "English", "Jokes for people who have broken production on a Friday.", 80, 16, 1000, 700, 350, "cubbon", organiser, "APPROVED", now);
        event("strings", "Strings at Sunset", "MUSIC", "Instrumental", "A quartet plays Carnatic and Western pieces as the light goes.", 110, 5, 1600, 1000, 550, "cubbon", organiser, "APPROVED", now);
        event("kabaddi", "Kabaddi Derby", "SPORTS", "Kannada", "Two neighbouring districts settle an old argument.", 90, 0, 900, 600, 300, "cubbon", organiser, "APPROVED", now);
        event("margazhi", "Margazhi Voices", "MUSIC", "Tamil", "Four young vocalists share one evening of the music season.", 180, 5, 1300, 850, 400, "marina", organiser, "APPROVED", now);
        event("filter", "Filter Coffee Stories", "COMEDY", "Tamil and English", "Gentle stand-up about parents, plumbing and proper coffee.", 85, 12, 900, 650, 400, "marina", organiser, "APPROVED", now);
        event("pending", "Midnight Mushaira", "MUSIC", "Urdu", "Poetry until the last train. Waiting for an admin to approve it.", 180, 16, 1200, 800, 400, "harbour", organiser, "PENDING", now);

        show("raga-1", "raga", evening(4, 19, 30));
        show("raga-2", "raga", evening(5, 16, 0));
        show("raga-3", "raga", evening(5, 19, 30));
        show("train-1", "train", evening(3, 20, 0));
        show("train-2", "train", evening(10, 20, 0));
        show("chair-1", "chair", evening(5, 18, 0));
        show("cricket-1", "cricket", evening(4, 17, 0));
        show("dhol-1", "dhol", evening(6, 19, 0));
        show("silent-1", "silent", evening(7, 19, 0));
        show("strings-1", "strings", evening(8, 17, 30));
        show("kabaddi-1", "kabaddi", evening(9, 18, 0));
        show("margazhi-1", "margazhi", evening(6, 18, 30));
        show("pending-1", "pending", evening(12, 22, 0));
        // These two count from the moment of the reset, so the 50% and 0% refund rules can be tested without moving the clock.
        show("code-1", "code", now.plus(Duration.ofHours(12)));
        show("filter-1", "filter", now.plus(Duration.ofHours(2)));

        coupon("FIRST10", "PERCENT", 10, 300, 0, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(60)), null, 0);
        coupon("FLAT200", "FLAT", 200, null, 1500, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(60)), null, 0);
        coupon("EXPIRED20", "PERCENT", 20, null, 0, now.minus(Duration.ofDays(30)), now.minus(Duration.ofDays(1)), null, 0);
        coupon("NEXTWEEK", "PERCENT", 15, null, 0, now.plus(Duration.ofDays(7)), now.plus(Duration.ofDays(14)), null, 0);
        coupon("LASTONE", "FLAT", 100, null, 0, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(60)), 1, 0);
        coupon("USEDUP", "FLAT", 100, null, 0, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(60)), 1, 1);

        List<String> all = new ArrayList<>();
        for (char row : SeatLayout.ROWS.toCharArray()) {
            IntStream.rangeClosed(1, SeatLayout.SEATS_PER_ROW).forEach(n -> all.add(row + "" + n));
        }
        paid("BOX001", boxOffice, "raga-1", "raga", List.of("A5", "A6", "A7", "A8", "B3", "B4"), now);
        paid("BOX002", boxOffice, "raga-1", "raga", List.of("C1", "C2", "C7", "C8", "D3", "D4"), now);
        paid("BOX003", boxOffice, "raga-1", "raga", List.of("E6", "E7", "E8", "E9", "H9", "H10"), now);
        for (int i = 0; i < all.size(); i += 5) {
            paid("CRK" + String.format("%03d", i), boxOffice, "cricket-1", "cricket", all.subList(i, i + 5), now);
        }
        paid("ASHA01", asha, "chair-1", "chair", List.of("C5", "C6"), now);
        paid("ASHA02", asha, "code-1", "code", List.of("D7", "D8"), now);
        paid("ASHA03", asha, "filter-1", "filter", List.of("G7"), now);
    }

    private Instant evening(int days, int hour, int minute) {
        return LocalDate.now(props.zone()).plusDays(days).atTime(LocalTime.of(hour, minute)).atZone(props.zone()).toInstant();
    }

    private void user(UUID id, String email, String name, String phone, User.Role role, String hash, Instant now) {
        db.sql("insert into users (id, email, password_hash, full_name, phone, role, created_at) values (?, ?, ?, ?, ?, ?, ?)")
                .params(java.util.Arrays.asList(id, email, hash, name, phone, role.name(), EventQueries.at(now))).update();
    }

    private void venue(String key, String name, String address, String city) {
        db.sql("insert into venues (id, name, address, city) values (?, ?, ?, ?)").params(id("venue-" + key), name, address, city).update();
    }

    private void event(String key, String title, String category, String language, String description, int minutes, int age,
                       int premium, int gold, int silver, String venue, UUID organiser, String status, Instant now) {
        db.sql("insert into events (id, title, category, language, description, duration_minutes, min_age, price_premium, price_gold,"
                        + " price_silver, venue_id, organiser_id, status, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(id("event-" + key), title, category, language, description, minutes, age, premium, gold, silver,
                        id("venue-" + venue), organiser, status, EventQueries.at(now)).update();
    }

    private void show(String key, String event, Instant startsAt) {
        db.sql("insert into shows (id, event_id, starts_at) values (?, ?, ?)")
                .params(id("show-" + key), id("event-" + event), EventQueries.at(startsAt)).update();
    }

    private void coupon(String code, String kind, int amount, Integer max, int min, Instant from, Instant until, Integer limit, int used) {
        db.sql("insert into coupons (code, kind, amount, max_discount, min_total, valid_from, valid_until, usage_limit, used)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .params(java.util.Arrays.asList(code, kind, amount, max, min, EventQueries.at(from), EventQueries.at(until), limit, used)).update();
    }

    /** A paid booking, complete with its payment and ticket code, exactly as the app would have saved it. */
    private void paid(String ref, UUID user, String show, String event, List<String> seats, Instant now) {
        String reference = "TKT-" + ref;
        UUID booking = id("booking-" + ref);
        BigDecimal[] price = db.sql("select price_premium, price_gold, price_silver from events where id = ?").param(id("event-" + event))
                .query((rs, n) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}).single();
        BigDecimal seatTotal = seats.stream().map(s -> price[SeatLayout.tier(s.charAt(0)).ordinal()]).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fee = props.feePerSeat().multiply(BigDecimal.valueOf(seats.size()));
        var at = EventQueries.at(now);
        db.sql("insert into bookings (id, reference, user_id, show_id, status, seat_total, discount, fee, total, hold_expires_at,"
                        + " ticket_code, created_at, confirmed_at) values (?, ?, ?, ?, 'CONFIRMED', ?, 0, ?, ?, ?, ?, ?, ?)")
                .params(booking, reference, user, id("show-" + show), seatTotal, fee, seatTotal.add(fee), at,
                        reference + "." + Signer.hmac(props.ticketSecret(), reference).substring(0, 24), at, at).update();
        for (String s : seats) {
            SeatLayout.Tier tier = SeatLayout.tier(s.charAt(0));
            db.sql("insert into booking_seats (id, booking_id, show_id, seat_code, tier, price, active) values (?, ?, ?, ?, ?, ?, true)")
                    .params(UUID.randomUUID(), booking, id("show-" + show), s, tier.name(), price[tier.ordinal()]).update();
        }
        db.sql("insert into payments (id, booking_id, idempotency_key, gateway_ref, amount, method, status, created_at)"
                        + " values (?, ?, ?, ?, ?, 'UPI', 'SUCCESS', ?)")
                .params(UUID.randomUUID(), booking, "sample", "FAKE-" + ref, seatTotal.add(fee), at).update();
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("ticketbooking:" + name).getBytes(StandardCharsets.UTF_8));
    }
}
