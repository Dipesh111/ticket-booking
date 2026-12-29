package com.ticketbooking;

import static org.assertj.core.api.Assertions.assertThat;

import com.ticketbooking.common.Signer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the whole app over HTTP against real PostgreSQL and Redis. Needs both to be running; see the README. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.test-mode=true",
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5432/ticketbooking_test}",
        "spring.data.redis.database=1"})
class ApiTest {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String WEBHOOK_SECRET = "local-only-webhook-secret-change-0003";

    @LocalServerPort
    int port;
    @Autowired
    JsonMapper json;
    @Autowired
    JdbcClient db;

    String asha;
    String ravi;

    record Reply(int status, JsonNode body, byte[] raw) {
        String text(String path) {
            return body.at(path).asString();
        }

        double number(String path) {
            return body.at(path).asDouble();
        }
    }

    @BeforeEach
    void reset() {
        assertThat(test("POST", "/reset", null).status()).isEqualTo(200);
        asha = login("asha@example.com");
        ravi = login("ravi@example.com");
    }

    // ---------- Events ----------

    @Test
    void searchFiltersSortsAndHidesUnapprovedEvents() {
        Reply all = call("GET", "/events?size=50", null, null);
        assertThat(all.number("/totalItems")).isEqualTo(11);
        assertThat(all.body().toString()).doesNotContain("Midnight Mushaira");
        assertThat(call("GET", "/events?category=MUSIC&city=Mumbai", null, null).number("/totalItems")).isEqualTo(1);
        assertThat(call("GET", "/events?q=RAGA", null, null).text("/items/0/title")).isEqualTo("Monsoon Raga Live");
        assertThat(call("GET", "/events?q=%25", null, null).number("/totalItems")).isZero();
        assertThat(call("GET", "/events?sort=PRICE_LOW", null, null).text("/items/0/title")).isEqualTo("Kabaddi Derby");
        assertThat(call("GET", "/events?q=cricket", null, null).body().at("/items/0/soldOut").asBoolean()).isTrue();
        assertThat(call("GET", "/events?size=51", null, null).text("/code")).isEqualTo("BAD_PAGE");
        assertThat(call("GET", "/events?category=OPERA", null, null).status()).isEqualTo(400);
        assertThat(call("GET", "/events/" + UUID.randomUUID(), null, null).status()).isEqualTo(404);
    }

    // ---------- Accounts ----------

    @Test
    void registrationChecksEveryField() {
        Reply bad = call("POST", "/auth/register", null, Map.of("email", "nope", "password", "Abcdefg1", "fullName", "", "phone", "12345"));
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.body().at("/fields").propertyNames()).containsExactlyInAnyOrder("email", "fullName", "phone");
        Map<String, String> person = Map.of("email", "New@Example.com", "password", "Abcdefg1", "fullName", "New Person");
        assertThat(call("POST", "/auth/register", null, person).text("/user/email")).isEqualTo("new@example.com");
        assertThat(call("POST", "/auth/register", null, person).text("/code")).isEqualTo("EMAIL_TAKEN");
        assertThat(call("POST", "/auth/register", null, Map.of("email", "a@b.co", "password", "Abcdef1", "fullName", "A")).text("/code"))
                .isEqualTo("WEAK_PASSWORD");
    }

    @Test
    void fiveWrongPasswordsLockTheAccountForFifteenMinutes() {
        for (int i = 0; i < 5; i++) {
            assertThat(signIn("ravi@example.com", "wrong").status()).isEqualTo(401);
        }
        assertThat(signIn("ravi@example.com", "Password@123").status()).isEqualTo(423);
        advance(16);
        assertThat(signIn("ravi@example.com", "Password@123").status()).isEqualTo(200);
    }

    @Test
    void rolesAreEnforced() {
        assertThat(call("GET", "/bookings", null, null).status()).isEqualTo(401);
        assertThat(call("GET", "/bookings", "not-a-token", null).status()).isEqualTo(401);
        for (String path : List.of("/admin/summary", "/organiser/events", "/gate/shows")) {
            assertThat(call("GET", path, asha, null).status()).as(path).isEqualTo(403);
        }
    }

    // ---------- Holds ----------

    @Test
    void onlyOneOfTwentyPeopleGetsTheSameSeat() throws Exception {
        String show = show("raga");
        List<Callable<Integer>> jobs = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String token = call("POST", "/auth/register", null, Map.of("email", "p" + i + "@example.com", "password", "Abcdefg1",
                    "fullName", "Person " + i)).text("/token");
            jobs.add(() -> hold(token, show, "J7", "J8").status());
        }
        List<Integer> codes = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(20)) {
            for (Future<Integer> f : pool.invokeAll(jobs)) {
                codes.add(f.get());
            }
        }
        assertThat(codes).filteredOn(c -> c == 201).hasSize(1);
        assertThat(codes).filteredOn(c -> c == 409).hasSize(19);
    }

    @Test
    void holdRules() {
        String show = show("raga");
        assertThat(hold(asha, show).text("/code")).isEqualTo("NO_SEATS");
        assertThat(hold(asha, show, "I1").text("/code")).isEqualTo("UNKNOWN_SEAT");
        assertThat(hold(asha, show, "A15").text("/code")).isEqualTo("UNKNOWN_SEAT");
        assertThat(hold(asha, show, "K1", "K2", "K3", "K4", "K5", "K6", "K7").text("/code")).isEqualTo("TOO_MANY_SEATS");
        assertThat(hold(asha, show, "A5").text("/code")).isEqualTo("SEATS_TAKEN");
        Reply six = hold(asha, show, "K1", "K2", "K3", "K4", "K5", "K6");
        assertThat(six.status()).isEqualTo(201);
        assertThat(six.number("/total")).isEqualTo(3180);
        // A partly free request takes nothing at all.
        assertThat(hold(ravi, show, "K6", "K7").status()).isEqualTo(409);
        assertThat(seat(show, "K7", null)).isEqualTo("AVAILABLE");
        // Choosing again swaps the seats, and may keep some of them.
        assertThat(hold(asha, show, "K6", "K7").status()).isEqualTo(201);
        assertThat(seat(show, "K1", null)).isEqualTo("AVAILABLE");
        assertThat(seat(show, "K7", asha)).isEqualTo("YOURS");
        assertThat(seat(show, "K7", ravi)).isEqualTo("HELD");
    }

    @Test
    void holdRunsOut() {
        String show = show("raga");
        String id = hold(asha, show, "K1").text("/id");
        advance(4);
        assertThat(seat(show, "K1", null)).isEqualTo("HELD");
        advance(1);
        assertThat(seat(show, "K1", null)).isEqualTo("AVAILABLE");
        assertThat(pay(asha, id, "a", null).text("/code")).isEqualTo("HOLD_EXPIRED");
        assertThat(booking(asha, id).text("/status")).isEqualTo("EXPIRED");
    }

    // ---------- Coupons ----------

    @ParameterizedTest
    @CsvSource({"first10,''", "EXPIRED20,COUPON_EXPIRED", "NEXTWEEK,COUPON_NOT_STARTED", "USEDUP,COUPON_USED_UP",
            "FLAT200,COUPON_MIN_TOTAL", "NOPE,COUPON_INVALID"})
    void couponRules(String code, String error) {
        String id = hold(asha, show("raga"), "K1").text("/id");
        Reply r = call("POST", "/bookings/" + id + "/coupon", asha, Map.of("code", code));
        assertThat(error.isEmpty() ? "" : r.text("/code")).isEqualTo(error);
        assertThat(booking(asha, id).number("/total")).isEqualTo(error.isEmpty() ? 480 : 530);
    }

    @Test
    void lastCouponUseGoesToOnePersonOnly() {
        String a = hold(asha, show("raga"), "K1").text("/id");
        String b = hold(ravi, show("raga"), "K2").text("/id");
        call("POST", "/bookings/" + a + "/coupon", asha, Map.of("code", "LASTONE"));
        call("POST", "/bookings/" + b + "/coupon", ravi, Map.of("code", "LASTONE"));
        assertThat(pay(asha, a, "a", null).status()).isEqualTo(200);
        assertThat(pay(ravi, b, "b", null).text("/code")).isEqualTo("COUPON_USED_UP");
        assertThat(booking(ravi, b).body().at("/payments").size()).isZero();
    }

    // ---------- Payments ----------

    @Test
    void payingConfirmsAndTheSameKeyNeverChargesTwice() throws Exception {
        String show = show("raga");
        String id = hold(asha, show, "D7", "D8").text("/id");
        List<Callable<Integer>> clicks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            clicks.add(() -> pay(asha, id, "one-key", null).status());
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (Future<Integer> f : pool.invokeAll(clicks)) {
                assertThat(f.get()).isEqualTo(200);
            }
        }
        Reply b = booking(asha, id);
        assertThat(b.text("/status")).isEqualTo("CONFIRMED");
        assertThat(b.number("/total")).isEqualTo(1860);
        assertThat(b.body().at("/payments").size()).isEqualTo(1);
        assertThat(seat(show, "D7", null)).isEqualTo("SOLD");
        assertThat(pay(asha, id, "other-key", null).text("/code")).isEqualTo("ALREADY_PAID");
        assertThat(new String(call("GET", "/bookings/" + id + "/ticket", asha, null).raw(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(call("GET", "/bookings/" + id + "/qr", asha, null).raw()[1]).isEqualTo((byte) 'P');
    }

    @Test
    void declinedPaymentCanBeTriedAgain() {
        String id = hold(asha, show("raga"), "K1").text("/id");
        assertThat(pay(asha, id, "a", "DECLINED").status()).isEqualTo(402);
        assertThat(booking(asha, id).text("/status")).isEqualTo("HELD");
        assertThat(pay(asha, id, "b", null).status()).isEqualTo(200);
    }

    @Test
    void lateAnswerInsideTheHoldConfirms() {
        String id = hold(asha, show("raga"), "K1").text("/id");
        assertThat(pay(asha, id, "a", "TIMEOUT").status()).isEqualTo(202);
        assertThat(pay(asha, id, "b", null).text("/code")).isEqualTo("PAYMENT_IN_PROGRESS");
        advance(1);
        await(() -> booking(asha, id).text("/status").equals("CONFIRMED"));
    }

    @Test
    void lateAnswerAfterTheHoldIsRefundedInFull() {
        String show = show("raga");
        String id = hold(asha, show, "K1").text("/id");
        pay(asha, id, "a", "TIMEOUT");
        advance(6);
        await(() -> booking(asha, id).text("/refunds/0/status").equals("COMPLETED"));
        Reply b = booking(asha, id);
        assertThat(b.text("/status")).isEqualTo("EXPIRED");
        assertThat(b.number("/refunds/0/amount")).isEqualTo(530);
        assertThat(seat(show, "K1", null)).isEqualTo("AVAILABLE");
    }

    @Test
    void webhookNeedsAGoodSignatureAndRepeatsDoNothing() {
        String id = hold(asha, show("raga"), "K1").text("/id");
        pay(asha, id, "a", "TIMEOUT");
        String ref = db.sql("select gateway_ref from payments where booking_id = :id").param("id", UUID.fromString(id)).query(String.class).single();
        Map<String, String> body = Map.of("gatewayRef", ref, "status", "SUCCESS");
        assertThat(send("POST", "/payments/webhook", null, body, "X-Signature", "wrong").status()).isEqualTo(401);
        assertThat(call("POST", "/payments/webhook", null, body).status()).isEqualTo(401);
        String signature = Signer.hmac(WEBHOOK_SECRET, ref + ":SUCCESS");
        for (int i = 0; i < 2; i++) {
            assertThat(send("POST", "/payments/webhook", null, body, "X-Signature", signature).status()).isEqualTo(204);
        }
        assertThat(booking(asha, id).text("/status")).isEqualTo("CONFIRMED");
        assertThat(booking(asha, id).body().at("/refunds").size()).isZero();
    }

    // ---------- Cancellation ----------

    @ParameterizedTest
    @CsvSource({"TKT-ASHA01,100,1900", "TKT-ASHA02,50,700", "TKT-ASHA03,0,0"})
    void refundDependsOnTheTimeLeft(String reference, int percent, double amount) {
        String id = idOf(reference);
        Reply quote = call("GET", "/bookings/" + id + "/cancellation", asha, null);
        assertThat(quote.number("/refundPercent")).isEqualTo(percent);
        assertThat(quote.number("/refundAmount")).isEqualTo(amount);
        Reply done = call("POST", "/bookings/" + id + "/cancel", asha, null);
        assertThat(done.text("/status")).isEqualTo("CANCELLED");
        assertThat(seat(done.text("/showId"), done.text("/seats/0/code"), null)).isEqualTo("AVAILABLE");
        assertThat(call("POST", "/bookings/" + id + "/cancel", asha, null).text("/code")).isEqualTo("CANNOT_CANCEL");
        if (amount > 0) {
            await(() -> booking(asha, id).text("/status").equals("REFUNDED"));
        } else {
            assertThat(done.body().at("/refunds").size()).isZero();
        }
        // The freed seats can be sold again.
        assertThat(hold(ravi, done.text("/showId"), done.text("/seats/0/code")).status()).isEqualTo(201);
    }

    @Test
    void anotherPersonsBookingLooksMissing() {
        String id = idOf("TKT-ASHA01");
        for (String path : List.of("", "/cancellation", "/ticket", "/qr")) {
            assertThat(call("GET", "/bookings/" + id + path, ravi, null).status()).as(path).isEqualTo(404);
        }
        assertThat(call("POST", "/bookings/" + id + "/cancel", ravi, null).status()).isEqualTo(404);
    }

    // ---------- Staff ----------

    @Test
    void gateLetsATicketInOnce() {
        String gate = login("gate@example.com");
        Reply b = booking(asha, idOf("TKT-ASHA02"));
        String code = b.text("/ticketCode");
        assertThat(scan(gate, show("raga"), code)).isEqualTo("WRONG_SHOW");
        assertThat(scan(gate, b.text("/showId"), code)).isEqualTo("VALID");
        assertThat(scan(gate, b.text("/showId"), code)).isEqualTo("ALREADY_USED");
        assertThat(scan(gate, b.text("/showId"), "TKT-ASHA02.000000000000000000000000")).isEqualTo("NOT_VALID");
        assertThat(call("POST", "/bookings/" + b.text("/id") + "/cancel", asha, null).text("/code")).isEqualTo("CANNOT_CANCEL");
        Reply other = booking(asha, idOf("TKT-ASHA01"));
        call("POST", "/bookings/" + other.text("/id") + "/cancel", asha, null);
        assertThat(scan(gate, other.text("/showId"), other.text("/ticketCode"))).isEqualTo("CANCELLED");
    }

    @Test
    void organiserCreatesAndAdminApproves() {
        String organiser = login("organiser2@example.com");
        String admin = login("admin@example.com");
        String venue = call("GET", "/organiser/venues", organiser, null).text("/0/id");
        Map<String, Object> event = new java.util.HashMap<>(Map.of("title", "Test Night", "category", "COMEDY", "language", "English",
                "description", "A test.", "durationMinutes", 60, "minAge", 0, "pricePremium", 300, "priceGold", 200, "priceSilver", 100));
        event.put("venueId", venue);
        event.put("showTimes", List.of(Instant.now().minusSeconds(60).toString()));
        assertThat(call("POST", "/organiser/events", organiser, event).text("/code")).isEqualTo("SHOW_IN_PAST");
        event.put("showTimes", List.of(Instant.now().plus(Duration.ofDays(3)).toString()));
        Reply made = call("POST", "/organiser/events", organiser, event);
        assertThat(made.status()).isEqualTo(201);
        String id = made.text("/id");
        assertThat(call("GET", "/events/" + id, null, null).status()).isEqualTo(404);
        assertThat(call("POST", "/admin/events/" + id + "/review", admin, Map.of("approve", false)).text("/code")).isEqualTo("REASON_NEEDED");
        assertThat(call("POST", "/admin/events/" + id + "/review", admin, Map.of("approve", true)).status()).isEqualTo(204);
        assertThat(call("GET", "/events/" + id, null, null).status()).isEqualTo(200);
        assertThat(call("GET", "/organiser/events", organiser, null).body().size()).isEqualTo(1);
        event.put("pricePremium", 100);
        assertThat(call("POST", "/organiser/events", organiser, event).text("/code")).isEqualTo("PRICE_ORDER");
        event.put("priceGold", 0);
        assertThat(call("POST", "/organiser/events", organiser, event).body().at("/fields").has("priceGold")).isTrue();
    }

    @Test
    void adminTotalsMatchTheDatabase() {
        String admin = login("admin@example.com");
        call("POST", "/bookings/" + idOf("TKT-ASHA01") + "/cancel", asha, null);
        Reply s = call("GET", "/admin/summary", admin, null);
        double paid = db.sql("select sum(amount) from payments where status = 'SUCCESS'").query(Double.class).single();
        assertThat(s.number("/paid")).isEqualTo(paid);
        assertThat(s.number("/net")).isEqualTo(paid - 1900);
        assertThat(call("GET", "/admin/bookings?q=asha", admin, null).number("/totalItems")).isEqualTo(3);
        assertThat(call("GET", "/admin/coupons", admin, null).body().size()).isEqualTo(6);
    }

    // ---------- Test controls and practice bugs ----------

    @Test
    void testControlsNeedTheirKey() {
        assertThat(call("GET", "/test/state", null, null).status()).isEqualTo(401);
        assertThat(test("PUT", "/bugs", Map.of("ids", List.of("BUG-99"))).text("/code")).isEqualTo("UNKNOWN_BUG");
        assertThat(test("PUT", "/hold", Map.of("seconds", 20)).number("/holdSeconds")).isEqualTo(20);
        assertThat(hold(asha, show("raga"), "K1").number("/holdSecondsLeft")).isBetween(18.0, 20.0);
    }

    @Test
    void everyPracticeBugChangesTheBehaviourItShould() {
        String raga = show("raga");
        bug("BUG-01");
        assertThat(call("GET", "/events?category=MUSIC&city=Mumbai", null, null).number("/totalItems")).isGreaterThan(1);
        bug("BUG-02");
        assertThat(call("GET", "/events?sort=PRICE_LOW", null, null).text("/items/0/title")).isNotEqualTo("Kabaddi Derby");
        bug("BUG-03");
        assertThat(hold(asha, raga, "K1", "K2").number("/fee")).isEqualTo(30);
        bug("BUG-04");
        assertThat(call("POST", "/auth/register", null, Map.of("email", "s@b.co", "password", "abcd", "fullName", "S")).status()).isEqualTo(201);
        bug("BUG-05");
        assertThat(hold(asha, raga, "K1", "K2", "K3", "K4", "K5", "K6", "K7").status()).isEqualTo(201);
        assertThat(hold(asha, raga, "K1", "K2", "K3", "K4", "K5", "K6", "K7", "K8").status()).isEqualTo(400);
        bug("BUG-06");
        String held = hold(asha, raga, "K1").text("/id");
        assertThat(call("POST", "/bookings/" + held + "/coupon", asha, Map.of("code", "EXPIRED20")).status()).isEqualTo(200);
        bug("BUG-07");
        assertThat(call("GET", "/bookings/" + idOf("TKT-ASHA02") + "/cancellation", asha, null).number("/refundPercent")).isEqualTo(100);
        bug("BUG-08");
        Reply cancelled = call("POST", "/bookings/" + idOf("TKT-ASHA01") + "/cancel", asha, null);
        assertThat(seat(cancelled.text("/showId"), "C5", null)).isEqualTo("SOLD");
        bug("BUG-09");
        String gate = login("gate@example.com");
        Reply b = booking(asha, idOf("TKT-ASHA02"));
        assertThat(scan(gate, b.text("/showId"), b.text("/ticketCode"))).isEqualTo("VALID");
        assertThat(scan(gate, b.text("/showId"), b.text("/ticketCode"))).isEqualTo("VALID");
        bug("BUG-10");
        for (int i = 0; i < 6; i++) {
            signIn("ravi@example.com", "wrong");
        }
        assertThat(signIn("ravi@example.com", "Password@123").status()).isEqualTo(200);
        bug("BUG-11");
        assertThat(booking(ravi, idOf("TKT-ASHA02")).status()).isEqualTo(200);
        bug("BUG-12");
        String twice = hold(asha, raga, "K9").text("/id");
        pay(asha, twice, "k", null);
        pay(asha, twice, "k", null);
        assertThat(booking(asha, twice).body().at("/payments").size()).isEqualTo(2);
        bug("BUG-13");
        for (String token : List.of(asha, ravi)) {
            assertThat(pay(token, hold(token, raga, "J1").text("/id"), "k", null).status()).isEqualTo(200);
        }
        bug("BUG-14");
        long start = System.nanoTime();
        seat(raga, "K1", null);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThan(Duration.ofSeconds(2));
        bug("BUG-15");
        String late = hold(ravi, raga, "K10").text("/id");
        pay(ravi, late, "k", "TIMEOUT");
        advance(6);
        await(() -> booking(ravi, late).text("/payments/0/status").equals("SUCCESS"));
        assertThat(booking(ravi, late).body().at("/refunds").size()).isZero();
    }

    // ---------- Helpers ----------

    private void bug(String id) {
        assertThat(test("PUT", "/bugs", Map.of("ids", List.of(id))).status()).isEqualTo(200);
    }

    private void advance(int minutes) {
        assertThat(test("POST", "/clock/advance", Map.of("minutes", minutes)).status()).isEqualTo(200);
    }

    private void await(BooleanSupplier done) {
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!done.getAsBoolean()) {
            assertThat(System.nanoTime()).as("still waiting after 20 seconds").isLessThan(end);
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private String show(String title) {
        String id = call("GET", "/events?q=" + title, null, null).text("/items/0/id");
        return call("GET", "/events/" + id, null, null).text("/shows/0/id");
    }

    private Reply hold(String token, String show, String... seats) {
        return call("POST", "/bookings", token, Map.of("showId", show, "seats", List.of(seats)));
    }

    private Reply pay(String token, String booking, String key, String simulate) {
        Map<String, String> body = simulate == null ? Map.of("method", "UPI") : Map.of("method", "UPI", "simulate", simulate);
        return send("POST", "/bookings/" + booking + "/payments", token, body, "Idempotency-Key", key);
    }

    private Reply booking(String token, String id) {
        return call("GET", "/bookings/" + id, token, null);
    }

    private String idOf(String reference) {
        return db.sql("select id from bookings where reference = :r").param("r", reference).query(UUID.class).single().toString();
    }

    private String seat(String show, String code, String token) {
        for (JsonNode row : call("GET", "/shows/" + show + "/seats", token, null).body().at("/rows")) {
            for (JsonNode s : row.at("/seats")) {
                if (s.at("/code").asString().equals(code)) {
                    return s.at("/status").asString();
                }
            }
        }
        throw new AssertionError("No seat " + code);
    }

    private String scan(String token, String show, String code) {
        return call("POST", "/gate/scan", token, Map.of("showId", show, "code", code)).text("/result");
    }

    private Reply signIn(String email, String password) {
        return call("POST", "/auth/login", null, Map.of("email", email, "password", password));
    }

    private String login(String email) {
        return signIn(email, "Password@123").text("/token");
    }

    private Reply test(String method, String path, Object body) {
        return send(method, "/test" + path, null, body, "X-Test-Key", "local-test-key");
    }

    private Reply call(String method, String path, String token, Object body) {
        return send(method, path, token, body, null, null);
    }

    private Reply send(String method, String path, String token, Object body, String header, String value) {
        try {
            HttpRequest.Builder r = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                    .header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            if (token != null) {
                r.header("Authorization", "Bearer " + token);
            }
            if (header != null) {
                r.header(header, value);
            }
            HttpResponse<byte[]> res = HTTP.send(r.build(), HttpResponse.BodyHandlers.ofByteArray());
            boolean isJson = res.headers().firstValue("Content-Type").orElse("").contains("json");
            return new Reply(res.statusCode(), json.readTree(isJson ? res.body() : "{}".getBytes(StandardCharsets.UTF_8)), res.body());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
