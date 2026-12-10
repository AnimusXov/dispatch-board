package io.github.animusxov.dispatch.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.animusxov.dispatch.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class IncidentApiIT extends IntegrationTest {

    @Test
    void dispatcherCreatesIncident() throws Exception {
        String token = token(DISPATCHER_NORTH);
        mvc.perform(asJson(token, post("/api/incidents"), Map.of(
                        "type", "FIRE", "priority", "P1", "address", "5 Mill Road", "description", "Smoke from roof")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern(".*/api/incidents/\\d+$")))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.number").value(matchesPattern("INC-\\d{4}-000031")))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.type").value("FIRE"))
                .andExpect(jsonPath("$.priority").value("P1"))
                .andExpect(jsonPath("$.address").value("5 Mill Road"))
                .andExpect(jsonPath("$.createdBy").value(DISPATCHER_NORTH))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.createdAt").value(matchesPattern("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z")))
                .andExpect(jsonPath("$.assignedUnits", hasSize(0)));
    }

    @Test
    void incidentNumbersArePerAgency() throws Exception {
        JsonNode north = createIncident(token(DISPATCHER_NORTH), "THEFT", "P4", "1 North Road", "");
        JsonNode south = createIncident(token(DISPATCHER_SOUTH), "THEFT", "P4", "1 South Road", "");
        assertThat(north.get("number").asText()).endsWith("-000031");
        assertThat(south.get("number").asText()).endsWith("-000031");
    }

    @Test
    void invalidCreateReturnsErrorsMap() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("priority", "P1");
        body.put("address", "ab");
        body.put("description", "x".repeat(2001));
        mvc.perform(asJson(token(DISPATCHER_NORTH), post("/api/incidents"), body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.type").exists())
                .andExpect(jsonPath("$.errors.address").exists())
                .andExpect(jsonPath("$.errors.description").exists())
                .andExpect(jsonPath("$.errors.priority").doesNotExist());
    }

    @Test
    void unknownEnumValueIs400() throws Exception {
        mvc.perform(asJson(token(DISPATCHER_NORTH), post("/api/incidents"),
                        Map.of("type", "ALIENS", "priority", "P1", "address", "5 Mill Road")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void officerCannotCreateIncident() throws Exception {
        mvc.perform(asJson(token(OFFICER_NORTH), post("/api/incidents"),
                        Map.of("type", "FIRE", "priority", "P1", "address", "5 Mill Road")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void officerCanReadIncidents() throws Exception {
        long id = createIncident(token(DISPATCHER_NORTH), "FIRE", "P2", "9 Oak Street", "").get("id").asLong();
        mvc.perform(as(token(OFFICER_NORTH), get("/api/incidents/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void otherAgencysIncidentIsNotFound() throws Exception {
        JsonNode incident = createIncident(token(DISPATCHER_NORTH), "FIRE", "P2", "9 Oak Street", "");
        long id = incident.get("id").asLong();
        String south = token(DISPATCHER_SOUTH);

        mvc.perform(as(south, get("/api/incidents/{id}", id)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(asJson(south, patch("/api/incidents/{id}", id), Map.of("priority", "P4", "version", 0)))
                .andExpect(status().isNotFound());
        mvc.perform(asJson(south, post("/api/incidents/{id}/assignments", id),
                        Map.of("unitId", unitId(south, "S-22"))))
                .andExpect(status().isNotFound());
        mvc.perform(as(south, get("/api/incidents/{id}/audit", id)))
                .andExpect(status().isNotFound());
        // ...and a north unit is invisible to the south dispatcher on its own incidents too.
        long southIncident = createIncident(south, "FIRE", "P2", "1 Valley Road", "").get("id").asLong();
        mvc.perform(asJson(south, post("/api/incidents/{id}/assignments", southIncident),
                        Map.of("unitId", unitId(token(DISPATCHER_NORTH), "N-12"))))
                .andExpect(status().isNotFound());
        // The south list never contains north incidents.
        JsonNode southList = read(mvc.perform(as(south, get("/api/incidents").param("size", "200")))
                .andExpect(status().isOk()).andReturn());
        for (JsonNode item : southList.get("items")) {
            assertThat(item.get("id").asLong()).isNotEqualTo(id);
        }
    }

    @Test
    void staleVersionIs409() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "FIRE", "P2", "9 Oak Street", "").get("id").asLong();

        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P1", "version", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("P1"))
                .andExpect(jsonPath("$.version").value(1));

        // A second client still holding version 0 loses.
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P3", "version", 0)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"))
                .andExpect(jsonPath("$.title").value("Conflict"));

        mvc.perform(as(token, get("/api/incidents/{id}", id)))
                .andExpect(jsonPath("$.priority").value("P1"));
    }

    @Test
    void patchRequiresVersion() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "FIRE", "P2", "9 Oak Street", "").get("id").asLong();
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.version").exists());
    }

    @Test
    void invalidTransitionIs409() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "FIRE", "P2", "9 Oak Street", "").get("id").asLong();

        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("status", "ON_SCENE", "version", 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("status", "CLOSED", "version", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("status", "NEW", "version", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    void failedPatchChangesNothing() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "FIRE", "P2", "9 Oak Street", "").get("id").asLong();
        // Priority change and illegal status in one request: the whole request is rolled back.
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id),
                        Map.of("priority", "P1", "status", "ON_SCENE", "version", 0)))
                .andExpect(status().isConflict());
        mvc.perform(as(token, get("/api/incidents/{id}", id)))
                .andExpect(jsonPath("$.priority").value("P2"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void assigningAvailableUnitDispatchesIncident() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "MEDICAL", "P1", "12 Oak Street", "Collapsed").get("id").asLong();
        long unit = unitId(token, "N-17");

        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISPATCHED"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.assignedUnits", hasSize(1)))
                .andExpect(jsonPath("$.assignedUnits[0].unitId").value(unit))
                .andExpect(jsonPath("$.assignedUnits[0].callSign").value("N-17"))
                .andExpect(jsonPath("$.assignedUnits[0].status").value("EN_ROUTE"));

        JsonNode unitView = unit(token, unit);
        assertThat(unitView.get("status").asText()).isEqualTo("EN_ROUTE");
        assertThat(unitView.get("incidentId").asLong()).isEqualTo(id);
        assertThat(unitView.get("incidentNumber").asText()).startsWith("INC-");
    }

    @Test
    void assigningBusyUnitIs409() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long first = createIncident(token, "MEDICAL", "P1", "12 Oak Street", "").get("id").asLong();
        long second = createIncident(token, "FIRE", "P2", "5 Mill Road", "").get("id").asLong();
        long unit = unitId(token, "N-17");
        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", first), Map.of("unitId", unit)))
                .andExpect(status().isOk());

        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", second), Map.of("unitId", unit)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIT_BUSY"));
        // Out-of-service units are not available either.
        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", second),
                        Map.of("unitId", unitId(token, "N-18"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNIT_BUSY"));
        mvc.perform(as(token, get("/api/incidents/{id}", second)))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.assignedUnits", hasSize(0)));
    }

    @Test
    void closingReleasesUnits() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "ASSAULT", "P1", "3 Church Street", "").get("id").asLong();
        long unitA = unitId(token, "N-12");
        long unitB = unitId(token, "N-17");
        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unitA)))
                .andExpect(status().isOk());
        JsonNode afterSecond = read(mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id),
                        Map.of("unitId", unitB)))
                .andExpect(jsonPath("$.assignedUnits", hasSize(2)))
                .andReturn());

        mvc.perform(asJson(token, patch("/api/incidents/{id}", id),
                        Map.of("status", "CLOSED", "version", afterSecond.get("version").asLong())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.assignedUnits", hasSize(0)));

        for (long unit : List.of(unitA, unitB)) {
            JsonNode view = unit(token, unit);
            assertThat(view.get("status").asText()).isEqualTo("AVAILABLE");
            assertThat(view.get("incidentId").isNull()).isTrue();
        }
        // A closed incident takes no more units.
        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unitA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    void unassignReturnsUnitToAvailable() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "TRAFFIC", "P3", "8 Pine Lane", "").get("id").asLong();
        long unit = unitId(token, "N-17");
        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unit)))
                .andExpect(status().isOk());

        mvc.perform(as(token, delete("/api/incidents/{id}/assignments/{unitId}", id, unit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedUnits", hasSize(0)))
                .andExpect(jsonPath("$.status").value("DISPATCHED"));
        assertThat(unit(token, unit).get("status").asText()).isEqualTo("AVAILABLE");

        mvc.perform(as(token, delete("/api/incidents/{id}/assignments/{unitId}", id, unit)))
                .andExpect(status().isNotFound());
    }

    @Test
    void auditEntriesAreWrittenForEveryChange() throws Exception {
        String token = token(DISPATCHER_NORTH);
        JsonNode created = createIncident(token, "FIRE", "P1", "5 Mill Road", "Smoke");
        long id = created.get("id").asLong();
        long unit = unitId(token, "N-17");
        JsonNode assigned = read(mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id),
                Map.of("unitId", unit))).andReturn());
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id),
                        Map.of("description", "Smoke and flames", "status", "CLOSED",
                                "version", assigned.get("version").asLong())))
                .andExpect(status().isOk());

        JsonNode trail = read(mvc.perform(as(token(OFFICER_NORTH), get("/api/incidents/{id}/audit", id)))
                .andExpect(status().isOk())
                .andReturn());
        List<String> actions = new ArrayList<>();
        trail.forEach(entry -> actions.add(entry.get("action").asText()));
        assertThat(actions).containsExactly(
                "INCIDENT_CREATED", "UNIT_ASSIGNED", "STATUS_CHANGED",
                "INCIDENT_UPDATED", "STATUS_CHANGED", "UNIT_UNASSIGNED");
        JsonNode first = trail.get(0);
        assertThat(first.get("actor").asText()).isEqualTo(DISPATCHER_NORTH);
        assertThat(first.get("entityType").asText()).isEqualTo("INCIDENT");
        assertThat(first.get("entityId").asLong()).isEqualTo(id);
        assertThat(first.get("details").asText()).isEqualTo("priority=P1 type=FIRE");
        assertThat(trail.get(4).get("details").asText()).isEqualTo("DISPATCHED->CLOSED");

        // Agency-wide log: admin only, newest first, includes the unit's own status changes.
        mvc.perform(as(token, get("/api/audit"))).andExpect(status().isForbidden());
        JsonNode log = read(mvc.perform(as(token(ADMIN_NORTH), get("/api/audit").param("size", "5")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(5)))
                .andExpect(jsonPath("$.nextCursor").isString())
                .andReturn());
        assertThat(log.get("items").get(0).get("action").asText()).isIn("UNIT_UNASSIGNED", "UNIT_STATUS_CHANGED");
    }

    @Test
    void failedChangesWriteNoAudit() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "FIRE", "P1", "5 Mill Road", "").get("id").asLong();
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id),
                        Map.of("priority", "P2", "status", "ON_SCENE", "version", 0)))
                .andExpect(status().isConflict());
        mvc.perform(as(token, get("/api/incidents/{id}/audit", id)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action").value("INCIDENT_CREATED"));
    }

    @Test
    void locationHeaderPointsToTheIncident() throws Exception {
        String token = token(DISPATCHER_NORTH);
        String location = mvc.perform(asJson(token, post("/api/incidents"),
                        Map.of("type", "OTHER", "priority", "P4", "address", "7 Elm Court")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        mvc.perform(as(token, get(location))).andExpect(status().isOk());
    }

    @Test
    void missingDescriptionIsReturnedAsEmptyString() throws Exception {
        mvc.perform(asJson(token(DISPATCHER_NORTH), post("/api/incidents"),
                        Map.of("type", "OTHER", "priority", "P4", "address", "7 Elm Court")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(""));
    }

    @Test
    void everyUnitChangeOnAnIncidentBumpsItsVersion() throws Exception {
        String token = token(DISPATCHER_NORTH);
        long id = createIncident(token, "TRAFFIC", "P3", "8 Pine Lane", "").get("id").asLong();
        long unit = unitId(token, "N-12");

        long v1 = read(mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unit)))
                .andExpect(status().isOk()).andReturn()).get("version").asLong();
        assertThat(v1).isEqualTo(1);

        // Unit arrives: incident DISPATCHED -> ON_SCENE.
        mvc.perform(asJson(token(OFFICER_NORTH), patch("/api/units/{id}/status", unit), Map.of("status", "ON_SCENE")))
                .andExpect(status().isOk());
        long v2 = read(mvc.perform(as(token, get("/api/incidents/{id}", id))).andReturn()).get("version").asLong();
        assertThat(v2).isGreaterThan(v1);

        // Unit status change without an incident status change still counts.
        mvc.perform(asJson(token, patch("/api/units/{id}/status", unit), Map.of("status", "EN_ROUTE")))
                .andExpect(status().isOk());
        long v3 = read(mvc.perform(as(token, get("/api/incidents/{id}", id))).andReturn()).get("version").asLong();
        assertThat(v3).isGreaterThan(v2);

        long v4 = read(mvc.perform(as(token, delete("/api/incidents/{id}/assignments/{unitId}", id, unit)))
                .andExpect(status().isOk()).andReturn()).get("version").asLong();
        assertThat(v4).isGreaterThan(v3);

        // A client holding the pre-unassign version is told to reload.
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P1", "version", v3)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
    }
}
