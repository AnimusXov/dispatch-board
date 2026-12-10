package io.github.animusxov.dispatch.perf;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Opt-in bulk data load for performance measurements; never active unless
 * {@code app.perf.generate=true} (the {@code perf} profile sets it). Skips the load when the
 * agency already has at least the requested number of incidents.
 */
@Component
@ConditionalOnProperty(name = "app.perf.generate", havingValue = "true")
public class PerfDataRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PerfDataRunner.class);

    private final JdbcTemplate jdbc;
    private final long agencyId;
    private final int count;

    public PerfDataRunner(JdbcTemplate jdbc,
                          @Value("${app.perf.agency-id:1}") long agencyId,
                          @Value("${app.perf.incidents:1000000}") int count) {
        this.jdbc = jdbc;
        this.agencyId = agencyId;
        this.count = count;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long existing = jdbc.queryForObject("SELECT count(*) FROM incidents WHERE agency_id = ?", Long.class, agencyId);
        if (existing != null && existing >= count) {
            log.info("Agency {} already has {} incidents, skipping generation", agencyId, existing);
            return;
        }
        new IncidentBulkGenerator(jdbc).generate(agencyId, count);
    }
}
