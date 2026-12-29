package com.ticketbooking.testing;

import com.ticketbooking.common.AppProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * The clock, the hold length and the bug switches. They live in Redis so that several copies of the app agree.
 * With test mode off this class never reads Redis: the clock is real and every bug is off.
 */
@Component
@RequiredArgsConstructor
public class TestControls {
    private static final String SETTINGS = "ticketbooking:test:settings";
    private static final String BUGS = "ticketbooking:test:bugs";

    private final AppProperties props;
    private final StringRedisTemplate redis;

    public boolean enabled() {
        return props.testMode();
    }

    public Instant now() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        return enabled() ? now.plusSeconds(setting("clockOffsetSeconds", 0)) : now;
    }

    public Duration holdTtl() {
        return enabled() ? Duration.ofSeconds(setting("holdSeconds", props.holdTtl().toSeconds())) : props.holdTtl();
    }

    public boolean on(Bug bug) {
        return enabled() && Boolean.TRUE.equals(redis.opsForSet().isMember(BUGS, bug.id));
    }

    public Set<String> activeBugs() {
        return redis.opsForSet().members(BUGS);
    }

    public void setBugs(Collection<Bug> bugs) {
        redis.delete(BUGS);
        if (!bugs.isEmpty()) {
            redis.opsForSet().add(BUGS, bugs.stream().map(b -> b.id).collect(Collectors.toSet()).toArray(String[]::new));
        }
    }

    public void setHoldSeconds(long seconds) {
        redis.opsForHash().put(SETTINGS, "holdSeconds", Long.toString(seconds));
    }

    public void moveClock(long seconds) {
        redis.opsForHash().increment(SETTINGS, "clockOffsetSeconds", seconds);
    }

    public long clockOffsetSeconds() {
        return setting("clockOffsetSeconds", 0);
    }

    public void clear() {
        redis.delete(Set.of(SETTINGS, BUGS));
    }

    private long setting(String name, long fallback) {
        Object v = redis.opsForHash().get(SETTINGS, name);
        return v == null ? fallback : Long.parseLong(v.toString());
    }
}
