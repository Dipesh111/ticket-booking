package com.ticketbooking.booking;

import com.ticketbooking.event.SeatLayout;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Seat holds in Redis. Each held seat is one key whose value is the booking id.
 * The scripts run atomically, so of two people who ask for a seat at the same moment only one gets it.
 */
@Component
@RequiredArgsConstructor
class SeatHolds {
    /** Takes all the seats or none. Seats this person already holds under an older booking may be carried over. */
    private static final RedisScript<List> ACQUIRE = new DefaultRedisScript<>("""
            local taken = {}
            for i, key in ipairs(KEYS) do
              local owner = redis.call('GET', key)
              if owner and owner ~= ARGV[1] and owner ~= ARGV[2] then taken[#taken + 1] = tostring(i) end
            end
            if #taken == 0 then
              for _, key in ipairs(KEYS) do redis.call('SET', key, ARGV[1], 'EX', ARGV[3]) end
            end
            return taken
            """, List.class);

    /** Frees only the seats that this booking still owns. */
    private static final RedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            local freed = 0
            for _, key in ipairs(KEYS) do
              if redis.call('GET', key) == ARGV[1] then freed = freed + redis.call('DEL', key) end
            end
            return freed
            """, Long.class);

    private final StringRedisTemplate redis;

    /** Returns the seats that somebody else holds. An empty list means that the hold succeeded. */
    List<String> acquire(UUID showId, List<String> seats, UUID bookingId, UUID replaces, Duration ttl) {
        // The booking row decides when a hold ends. The key lives a little longer, as a safety net only.
        List<?> taken = redis.execute(ACQUIRE, keys(showId, seats), bookingId.toString(),
                replaces == null ? "" : replaces.toString(), Long.toString(ttl.toSeconds() + 60));
        List<String> result = new ArrayList<>();
        for (Object index : taken) {
            result.add(seats.get(Integer.parseInt(index.toString()) - 1));
        }
        return result;
    }

    void release(UUID showId, Collection<String> seats, UUID bookingId) {
        if (!seats.isEmpty()) {
            redis.execute(RELEASE, keys(showId, seats), bookingId.toString());
        }
    }

    /** Seat code to booking id, for every held seat of a show. */
    Map<String, String> held(UUID showId) {
        List<String> codes = new ArrayList<>();
        for (char row : SeatLayout.ROWS.toCharArray()) {
            for (int n = 1; n <= SeatLayout.SEATS_PER_ROW; n++) {
                codes.add(row + "" + n);
            }
        }
        List<String> owners = redis.opsForValue().multiGet(keys(showId, codes));
        Map<String, String> held = new HashMap<>();
        for (int i = 0; i < codes.size(); i++) {
            if (owners.get(i) != null) {
                held.put(codes.get(i), owners.get(i));
            }
        }
        return held;
    }

    private static List<String> keys(UUID showId, Collection<String> seats) {
        return seats.stream().map(s -> "ticketbooking:hold:{" + showId + "}:" + s).toList();
    }
}
