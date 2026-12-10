package io.github.animusxov.dispatch.common;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/**
 * Current time at millisecond precision. PostgreSQL stores microseconds and the API shows
 * milliseconds; truncating once here keeps the stored value, the JSON value and the pagination
 * cursor identical.
 */
@Component
public class TimeSource {

    private final Clock clock;

    public TimeSource(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }
}
