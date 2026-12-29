package com.ticketbooking.testing;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.common.Signer;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exists only in test mode. Every call needs the X-Test-Key header. */
@Tag(name = "Test controls", description = "Only in test mode. Send the X-Test-Key header.")
@SecurityRequirements
@RestController
@ConditionalOnProperty(name = "app.test-mode", havingValue = "true")
@RequestMapping("/api/v1/test")
@RequiredArgsConstructor
class TestController {
    private final TestControls controls;
    private final SampleData sampleData;
    private final AppProperties props;

    record BugView(String id, Bug.Level level, boolean on) {}

    record State(Instant now, long clockOffsetMinutes, long holdSeconds, List<BugView> bugs) {}

    record HoldRequest(@NotNull @Min(value = 5, message = "Use 5 to 3600 seconds.") @Max(value = 3600, message = "Use 5 to 3600 seconds.") Integer seconds) {}

    record ClockRequest(@NotNull @Min(value = 1, message = "Use 1 to 43200 minutes.") @Max(value = 43200, message = "Use 1 to 43200 minutes.") Integer minutes) {}

    /** The complete list of what should be on. Bugs may be named by id, or all at once by level. */
    record BugsRequest(List<String> ids, List<Bug.Level> levels) {}

    @ModelAttribute
    void checkKey(@RequestHeader(value = "X-Test-Key", required = false) String key) {
        if (!Signer.same(props.testKey(), key)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_TEST_KEY", "Send the right X-Test-Key header.");
        }
    }

    @GetMapping("/state")
    State state() {
        Set<String> on = controls.activeBugs();
        return new State(controls.now(), controls.clockOffsetSeconds() / 60, controls.holdTtl().toSeconds(),
                Arrays.stream(Bug.values()).map(b -> new BugView(b.id, b.level, on.contains(b.id))).toList());
    }

    /** Deletes all data, loads the sample data again, resets the clock and turns every bug off. */
    @PostMapping("/reset")
    State reset() {
        sampleData.reset();
        return state();
    }

    @PutMapping("/hold")
    State hold(@Valid @RequestBody HoldRequest r) {
        controls.setHoldSeconds(r.seconds());
        return state();
    }

    /** Moves the app's clock forward, for example to make a hold run out or a show start. Reset puts it back. */
    @PostMapping("/clock/advance")
    State advance(@Valid @RequestBody ClockRequest r) {
        controls.moveClock(Duration.ofMinutes(r.minutes()).toSeconds());
        return state();
    }

    @PutMapping("/bugs")
    State bugs(@RequestBody BugsRequest r) {
        List<String> ids = r.ids() == null ? List.of() : r.ids();
        List<Bug.Level> levels = r.levels() == null ? List.of() : r.levels();
        List<String> known = Arrays.stream(Bug.values()).map(b -> b.id).toList();
        List<String> unknown = new ArrayList<>(ids);
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            throw ApiException.bad("UNKNOWN_BUG", "There is no bug called " + String.join(", ", unknown) + ".");
        }
        controls.setBugs(Arrays.stream(Bug.values()).filter(b -> ids.contains(b.id) || levels.contains(b.level)).toList());
        return state();
    }
}
