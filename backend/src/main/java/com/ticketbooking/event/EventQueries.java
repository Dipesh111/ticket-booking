package com.ticketbooking.event;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.testing.Bug;
import com.ticketbooking.testing.TestControls;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public, read-only event pages. Plain SQL, because these are the busiest queries. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueries {
    public enum Sort { DATE, PRICE_LOW, PRICE_HIGH, TITLE }

    private final JdbcClient db;
    private final TestControls controls;
    private final AppProperties props;

    public record EventCard(UUID id, String title, Event.Category category, String language, String venue, String city,
                            Instant nextShow, BigDecimal fromPrice, int availableSeats, boolean soldOut) {}

    public record Page<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
        public static <T> Page<T> of(List<T> items, int page, int size, long total) {
            return new Page<>(items, page, size, total, (int) Math.ceil((double) total / size));
        }
    }

    public record ShowView(UUID id, Instant startsAt, int availableSeats, boolean soldOut) {}

    public record EventDetail(UUID id, String title, Event.Category category, String language, String description,
                              int durationMinutes, int minAge, String venue, String address, String city,
                              BigDecimal pricePremium, BigDecimal priceGold, BigDecimal priceSilver, List<ShowView> shows) {}

    public Page<EventCard> search(String q, String city, Event.Category category, LocalDate date, Sort sort, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        params.put("now", at(controls.now()));
        StringBuilder where = new StringBuilder(" where e.status = 'APPROVED'");
        String showFilter = "";
        if (q != null && !q.isBlank()) {
            where.append(" and (lower(e.title) like :q or lower(v.name) like :q)");
            params.put("q", "%" + q.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (category != null) {
            where.append(" and e.category = :category");
            params.put("category", category.name());
        }
        if (city != null && !city.isBlank() && !(category != null && controls.on(Bug.FILTER_IGNORES_CITY))) {
            where.append(" and v.city = :city");
            params.put("city", city.trim());
        }
        if (date != null) {
            showFilter = " and s.starts_at >= :dayStart and s.starts_at < :dayEnd";
            params.put("dayStart", at(date.atStartOfDay(props.zone()).toInstant()));
            params.put("dayEnd", at(date.plusDays(1).atStartOfDay(props.zone()).toInstant()));
        }
        String from = " from events e join venues v on v.id = e.venue_id"
                + " join shows s on s.event_id = e.id and s.starts_at > :now" + showFilter + where;
        long total = db.sql("select count(distinct e.id)" + from).params(params).query(Long.class).single();

        boolean reversed = controls.on(Bug.PRICE_SORT_REVERSED);
        String order = switch (sort) {
            case DATE -> "next_show, e.title";
            case PRICE_LOW -> "e.price_silver" + (reversed ? " desc" : "") + ", e.title";
            case PRICE_HIGH -> "e.price_silver" + (reversed ? "" : " desc") + ", e.title";
            case TITLE -> "e.title";
        };
        params.put("limit", size);
        params.put("offset", (long) page * size);
        List<EventCard> items = db.sql("select e.id, e.title, e.category, e.language, v.name venue, v.city, min(s.starts_at) next_show,"
                        + " e.price_silver, count(s.id) * " + SeatLayout.CAPACITY
                        + " - sum((select count(*) from booking_seats b where b.show_id = s.id and b.active)) available"
                        + from + " group by e.id, v.name, v.city order by " + order + ", e.id limit :limit offset :offset")
                .params(params)
                .query((rs, n) -> {
                    int available = rs.getInt("available");
                    return new EventCard(rs.getObject("id", UUID.class), rs.getString("title"),
                            Event.Category.valueOf(rs.getString("category")), rs.getString("language"), rs.getString("venue"),
                            rs.getString("city"), instant(rs, "next_show"), rs.getBigDecimal("price_silver"),
                            available, available <= 0);
                }).list();
        return Page.of(items, page, size, total);
    }

    public EventDetail detail(UUID id) {
        List<ShowView> shows = db.sql("select s.id, s.starts_at, " + SeatLayout.CAPACITY
                        + " - (select count(*) from booking_seats b where b.show_id = s.id and b.active) available"
                        + " from shows s where s.event_id = :id and s.starts_at > :now order by s.starts_at")
                .param("id", id).param("now", at(controls.now()))
                .query((rs, n) -> new ShowView(rs.getObject("id", UUID.class), instant(rs, "starts_at"),
                        rs.getInt("available"), rs.getInt("available") <= 0)).list();
        return db.sql("select e.*, v.name venue, v.address, v.city from events e join venues v on v.id = e.venue_id"
                        + " where e.id = :id and e.status = 'APPROVED'").param("id", id)
                .query((rs, n) -> new EventDetail(id, rs.getString("title"), Event.Category.valueOf(rs.getString("category")),
                        rs.getString("language"), rs.getString("description"), rs.getInt("duration_minutes"), rs.getInt("min_age"),
                        rs.getString("venue"), rs.getString("address"), rs.getString("city"), rs.getBigDecimal("price_premium"),
                        rs.getBigDecimal("price_gold"), rs.getBigDecimal("price_silver"), shows))
                .optional().orElseThrow(() -> ApiException.notFound("Event"));
    }

    public List<String> cities() {
        return db.sql("select distinct v.city from venues v join events e on e.venue_id = v.id where e.status = 'APPROVED' order by 1")
                .query(String.class).list();
    }

    public static OffsetDateTime at(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }

    public static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }
}
