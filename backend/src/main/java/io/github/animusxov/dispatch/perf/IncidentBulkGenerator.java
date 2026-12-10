package io.github.animusxov.dispatch.perf;

import java.time.Duration;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Inserts large numbers of synthetic incidents with set-based SQL ({@code INSERT ... SELECT FROM
 * generate_series}), in chunks so progress is visible and no single transaction grows huge.
 * The data is deterministic (derived from hashes, not random()) so measurements are repeatable.
 *
 * <p>Distribution, roughly what a real board accumulates: 97% CLOSED and 1% each NEW, DISPATCHED,
 * ON_SCENE; priorities P1 10%, P2 20%, P3 40%, P4 30%; one incident per minute going back in time,
 * so a million rows cover about two years.
 */
public class IncidentBulkGenerator {

    private static final Logger log = LoggerFactory.getLogger(IncidentBulkGenerator.class);
    private static final int CHUNK = 100_000;

    private static final String INSERT_CHUNK = """
            INSERT INTO incidents (agency_id, number, type, priority, status, address, description,
                                   created_at, updated_at, created_by, version)
            SELECT ?,
                   'INC-' || to_char(x.ts AT TIME ZONE 'UTC', 'YYYY') || '-'
                       || lpad(x.seq::text, greatest(6, length(x.seq::text)), '0'),
                   (ARRAY['MEDICAL','FIRE','TRAFFIC','THEFT','ASSAULT','BURGLARY','DISTURBANCE','OTHER'])[1 + x.h % 8],
                   CASE WHEN x.p < 100 THEN 'P1' WHEN x.p < 300 THEN 'P2' WHEN x.p < 700 THEN 'P3' ELSE 'P4' END,
                   CASE WHEN x.s < 10 THEN 'NEW' WHEN x.s < 20 THEN 'DISPATCHED' WHEN x.s < 30 THEN 'ON_SCENE'
                        ELSE 'CLOSED' END,
                   (1 + x.h % 899) || ' ' || (ARRAY['Oak Street','Mill Road','Harbor Avenue','Pine Lane',
                        'Station Road','Maple Drive','Church Street','River Walk','Elm Court','Market Square',
                        'Birch Way','Cedar Close','Kings Road','Queens Parade','Bridge Street','Park Lane',
                        'Hill View','Orchard Row','Willow Bank','Forest Gate'])[1 + (x.h / 8) % 20],
                   (ARRAY['Caller reports a person collapsed','Smoke seen from a building',
                        'Vehicle collision blocking one lane','Item stolen from parked car',
                        'Two people fighting in the street','Window broken at the rear of a house',
                        'Loud party, neighbours complaining','Suspicious person looking into cars'])[1 + (x.h / 160) % 8]
                        || ' (ref ' || x.g || ')',
                   x.ts,
                   x.ts + INTERVAL '35 minutes',
                   ?,
                   0
              FROM (SELECT g,
                           ? + g AS seq,
                           date_trunc('milliseconds', now() - INTERVAL '1 day' - (? - g) * INTERVAL '1 minute') AS ts,
                           abs(hashtext('h' || g)) AS h,
                           abs(hashtext('p' || g)) % 1000 AS p,
                           abs(hashtext('s' || g)) % 1000 AS s
                      FROM generate_series(?, ?) AS g) AS x
            """;

    private final JdbcTemplate jdbc;

    public IncidentBulkGenerator(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc);
    }

    /** Generates {@code count} incidents for the agency and refreshes planner statistics. */
    public void generate(long agencyId, int count) {
        Long creator = jdbc.queryForObject(
                "SELECT id FROM users WHERE agency_id = ? ORDER BY (role = 'DISPATCHER') DESC, id LIMIT 1",
                Long.class, agencyId);
        Long baseSeq = jdbc.queryForObject("SELECT incident_seq FROM agencies WHERE id = ?", Long.class, agencyId);
        long started = System.nanoTime();
        for (int from = 1; from <= count; from += CHUNK) {
            int to = Math.min(count, from + CHUNK - 1);
            jdbc.update(INSERT_CHUNK, agencyId, creator, baseSeq, count, from, to);
            log.info("Generated {}/{} incidents for agency {}", to, count, agencyId);
        }
        jdbc.update("UPDATE agencies SET incident_seq = incident_seq + ? WHERE id = ?", count, agencyId);
        jdbc.execute("ANALYZE incidents");
        log.info("Generated {} incidents in {}", count, Duration.ofNanos(System.nanoTime() - started));
    }
}
