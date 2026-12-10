package io.github.animusxov.dispatch.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.AutoConfigureEmbeddedDatabase;
import io.zonky.test.db.AutoConfigureEmbeddedDatabase.DatabaseProvider;
import io.zonky.test.db.AutoConfigureEmbeddedDatabase.RefreshMode;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Base class for integration tests: the full application on a random port, backed by a real
 * embedded PostgreSQL 16 with all Flyway migrations (including demo data). Each test method gets
 * a fresh copy of the migrated database, so tests can change data freely.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureEmbeddedDatabase(provider = DatabaseProvider.ZONKY, refresh = RefreshMode.AFTER_EACH_TEST_METHOD)
@ActiveProfiles("test")
public abstract class IntegrationTest {

    protected static final String DISPATCHER_NORTH = "dispatcher.north";
    protected static final String OFFICER_NORTH = "officer.north";
    protected static final String ADMIN_NORTH = "admin.north";
    protected static final String DISPATCHER_SOUTH = "dispatcher.south";
    protected static final String PASSWORD = "demo123";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @LocalServerPort
    protected int port;

    protected String token(String username) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).get("token").asText();
    }

    protected MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    protected MockHttpServletRequestBuilder asJson(String token, MockHttpServletRequestBuilder request, Object body)
            throws Exception {
        return as(token, request).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected JsonNode createIncident(String token, String type, String priority, String address,
                                      String description) throws Exception {
        MvcResult result = mvc.perform(asJson(token, post("/api/incidents"), Map.of(
                        "type", type, "priority", priority, "address", address, "description", description)))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result);
    }

    protected long unitId(String token, String callSign) throws Exception {
        JsonNode units = read(mvc.perform(as(token, get("/api/units"))).andExpect(status().isOk()).andReturn());
        for (JsonNode unit : units) {
            if (unit.get("callSign").asText().equals(callSign)) {
                return unit.get("id").asLong();
            }
        }
        throw new AssertionError("No unit " + callSign);
    }

    protected JsonNode unit(String token, long unitId) throws Exception {
        JsonNode units = read(mvc.perform(as(token, get("/api/units"))).andExpect(status().isOk()).andReturn());
        for (JsonNode unit : units) {
            if (unit.get("id").asLong() == unitId) {
                return unit;
            }
        }
        throw new AssertionError("No unit " + unitId);
    }
}
