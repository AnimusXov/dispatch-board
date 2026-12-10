package io.github.animusxov.dispatch.perf;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.animusxov.dispatch.common.pagination.KeysetCursor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Not part of the regular build (the class name matches no test pattern). Run explicitly:
 * <pre>mvn verify -Dit.test=ListQueryPerformanceCheck -Dsurefire.skip=true</pre>
 * Starts the app with the "local" (embedded PostgreSQL) and "perf" (1,000,000 synthetic
 * incidents) profiles, then records EXPLAIN (ANALYZE, BUFFERS) plans and end-to-end API timings
 * in {@code target/perf/perf-report.txt}. Results are summarised in PERFORMANCE.md.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "perf"})
class ListQueryPerformanceCheck {

    private static final int RUNS = 25;
    private static final int DEEP_OFFSET = 500_000;

    /** Same shape as the SQL Hibernate produces for IncidentSearchRepositoryImpl. */
    private static final String SELECT = """
            SELECT i.id, i.agency_id, i.number, i.type, i.priority, i.status, i.address, i.description,
                   i.created_at, i.updated_at, i.version, u.id, u.username
              FROM incidents i JOIN users u ON u.id = i.created_by
             WHERE i.agency_id = 1
            """;
    private static final String ORDER = " ORDER BY i.created_at DESC, i.id DESC ";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    private final StringBuilder report = new StringBuilder();

    @Test
    void measure() throws Exception {
        line("PostgreSQL: " + jdbc.queryForObject("SELECT version()", String.class));
        line("Incidents, agency 1: " + jdbc.queryForObject("SELECT count(*) FROM incidents WHERE agency_id = 1", Long.class));
        line("Table size: " + jdbc.queryForObject("SELECT pg_size_pretty(pg_total_relation_size('incidents'))", String.class));
        line("shared_buffers: " + jdbc.queryForObject("SHOW shared_buffers", String.class)
                + ", work_mem: " + jdbc.queryForObject("SHOW work_mem", String.class));
        line("");

        Map<String, Object> deep = jdbc.queryForMap(
                "SELECT created_at, id FROM incidents WHERE agency_id = 1" + ORDER.replace("i.", "")
                        + " OFFSET " + DEEP_OFFSET + " LIMIT 1");
        Timestamp deepTs = (Timestamp) deep.get("created_at");
        long deepId = ((Number) deep.get("id")).longValue();
        String deepCursorSql = " AND i.created_at <= '" + deepTs.toInstant() + "' AND (i.created_at < '"
                + deepTs.toInstant() + "' OR i.id < " + deepId + ")";

        explain("1. First page (no filter)", SELECT + ORDER + "LIMIT 51");
        explain("2. Deep page, keyset (after row " + DEEP_OFFSET + ")", SELECT + deepCursorSql + ORDER + "LIMIT 51");
        explain("3. Deep page, OFFSET " + DEEP_OFFSET + " (for comparison, not used by the API)",
                SELECT + ORDER + "OFFSET " + DEEP_OFFSET + " LIMIT 51");
        explain("4. Filter status=NEW & priority=P1, first page",
                SELECT + " AND i.status IN ('NEW') AND i.priority IN ('P1')" + ORDER + "LIMIT 51");
        explain("5. Filter status=NEW,DISPATCHED,ON_SCENE (the open board), first page",
                SELECT + " AND i.status IN ('NEW','DISPATCHED','ON_SCENE')" + ORDER + "LIMIT 51");
        explain("6. Filter priority=P1, deep keyset page",
                SELECT + " AND i.priority IN ('P1')" + deepCursorSql + ORDER + "LIMIT 51");
        explain("7. q='oak' (common term), first page",
                SELECT + " AND (lower(i.address) LIKE '%oak%' ESCAPE '\\' OR lower(i.description) LIKE '%oak%' ESCAPE '\\')"
                        + ORDER + "LIMIT 51");
        explain("8. q='ref 777777' (rare term), first page",
                SELECT + " AND (lower(i.address) LIKE '%ref 777777%' ESCAPE '\\' OR lower(i.description) LIKE '%ref 777777%' ESCAPE '\\')"
                        + ORDER + "LIMIT 51");

        // End-to-end through the HTTP layer (MockMvc: no network), including JSON serialisation.
        String token = token();
        String deepCursor = new KeysetCursor(deepTs.toInstant(), deepId).encode();
        line("== End-to-end GET /api/incidents (size=50), " + RUNS + " runs after warm-up ==");
        time(token, "first page", get("/api/incidents"));
        time(token, "deep keyset page", get("/api/incidents").param("cursor", deepCursor));
        time(token, "status=NEW&priority=P1", get("/api/incidents").param("status", "NEW").param("priority", "P1"));
        time(token, "status=NEW,DISPATCHED,ON_SCENE", get("/api/incidents").param("status", "NEW,DISPATCHED,ON_SCENE"));
        time(token, "q=oak", get("/api/incidents").param("q", "oak"));

        Path out = Path.of("target", "perf", "perf-report.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report);
        System.out.println(report);
    }

    private void explain(String title, String sql) {
        // Warm the cache once so the plan shows the steady state, then measure.
        jdbc.queryForList(sql);
        List<String> plan = jdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS) " + sql, String.class);
        line("== " + title + " ==");
        line(sql.strip().replaceAll("\\s+", " "));
        plan.forEach(this::line);
        line("");
    }

    private void time(String token, String label, MockHttpServletRequestBuilder request) throws Exception {
        MockHttpServletRequestBuilder authed = request.header("Authorization", "Bearer " + token);
        for (int i = 0; i < 5; i++) {
            mvc.perform(authed).andExpect(status().isOk());
        }
        long[] nanos = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            long start = System.nanoTime();
            mvc.perform(authed).andExpect(status().isOk());
            nanos[i] = System.nanoTime() - start;
        }
        Arrays.sort(nanos);
        line(String.format("%-34s median %6.2f ms   p95 %6.2f ms   min %6.2f ms", label,
                nanos[RUNS / 2] / 1e6, nanos[(int) (RUNS * 0.95) - 1] / 1e6, nanos[0] / 1e6));
    }

    private String token() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dispatcher.north\",\"password\":\"demo123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private void line(String text) {
        report.append(text).append(System.lineSeparator());
    }
}
