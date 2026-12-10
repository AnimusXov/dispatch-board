package io.github.animusxov.dispatch.incident;

import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out {@code INC-<year>-<6-digit sequence>} numbers from a per-agency counter.
 * {@code UPDATE ... RETURNING} takes a row lock on the agency until the creating transaction
 * ends, so numbers are unique and gap-free per agency even with concurrent creates (a rolled-back
 * create releases its number). The sequence does not restart each year.
 */
@Component
public class IncidentNumberGenerator {

    private final JdbcTemplate jdbc;

    public IncidentNumberGenerator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String next(long agencyId, Instant createdAt) {
        Long seq = jdbc.queryForObject(
                "UPDATE agencies SET incident_seq = incident_seq + 1 WHERE id = ? RETURNING incident_seq",
                Long.class, agencyId);
        if (seq == null) {
            throw new IllegalStateException("Agency " + agencyId + " does not exist");
        }
        return format(createdAt.atZone(ZoneOffset.UTC).getYear(), seq);
    }

    static String format(int year, long seq) {
        return String.format("INC-%d-%06d", year, seq);
    }
}
