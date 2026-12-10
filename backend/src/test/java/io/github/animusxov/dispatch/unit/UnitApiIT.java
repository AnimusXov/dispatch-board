package io.github.animusxov.dispatch.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.animusxov.dispatch.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UnitApiIT extends IntegrationTest {

    @Test
    void listsAgencyUnitsByCallSign() throws Exception {
        JsonNode units = read(mvc.perform(as(token(OFFICER_NORTH), get("/api/units")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andReturn());
        List<String> callSigns = new ArrayList<>();
        units.forEach(u -> callSigns.add(u.get("callSign").asText()));
        assertThat(callSigns).containsExactly("N-11", "N-12", "N-13", "N-14", "N-15", "N-16", "N-17", "N-18");
        JsonNode n11 = units.get(0);
        assertThat(n11.get("status").asText()).isEqualTo("EN_ROUTE");
        assertThat(n11.get("incidentNumber").asText()).startsWith("INC-");
        assertThat(units.get(1).get("incidentId").isNull()).isTrue();
    }

    @Test
    void officerCanUpdateOwnUnitOnly() throws Exception {
        String officer = token(OFFICER_NORTH);
        String dispatcher = token(DISPATCHER_NORTH);
        long own = unitId(dispatcher, "N-12");
        long other = unitId(dispatcher, "N-17");

        mvc.perform(asJson(officer, patch("/api/units/{id}/status", own), Map.of("status", "OUT_OF_SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_OF_SERVICE"))
                .andExpect(jsonPath("$.callSign").value("N-12"));

        mvc.perform(asJson(officer, patch("/api/units/{id}/status", other), Map.of("status", "OUT_OF_SERVICE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        long southUnit = unitId(token(DISPATCHER_SOUTH), "S-21");
        mvc.perform(asJson(officer, patch("/api/units/{id}/status", southUnit), Map.of("status", "AVAILABLE")))
                .andExpect(status().isNotFound());

        mvc.perform(asJson(dispatcher, patch("/api/units/{id}/status", other), Map.of("status", "OUT_OF_SERVICE")))
                .andExpect(status().isOk());
    }

    @Test
    void unitOnSceneMovesDispatchedIncidentOnScene() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        long incident = createIncident(dispatcher, "MEDICAL", "P1", "12 Oak Street", "").get("id").asLong();
        long unit = unitId(dispatcher, "N-12");
        mvc.perform(asJson(dispatcher, post("/api/incidents/{id}/assignments", incident), Map.of("unitId", unit)))
                .andExpect(jsonPath("$.status").value("DISPATCHED"));

        mvc.perform(asJson(token(OFFICER_NORTH), patch("/api/units/{id}/status", unit), Map.of("status", "ON_SCENE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ON_SCENE"))
                .andExpect(jsonPath("$.incidentId").value(incident));

        mvc.perform(as(dispatcher, get("/api/incidents/{id}", incident)))
                .andExpect(jsonPath("$.status").value("ON_SCENE"))
                .andExpect(jsonPath("$.assignedUnits[0].status").value("ON_SCENE"));
    }

    @Test
    void unitBecomingAvailableLeavesItsIncident() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        long incident = createIncident(dispatcher, "MEDICAL", "P1", "12 Oak Street", "").get("id").asLong();
        long unit = unitId(dispatcher, "N-17");
        mvc.perform(asJson(dispatcher, post("/api/incidents/{id}/assignments", incident), Map.of("unitId", unit)));

        mvc.perform(asJson(dispatcher, patch("/api/units/{id}/status", unit), Map.of("status", "AVAILABLE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").isEmpty());
        mvc.perform(as(dispatcher, get("/api/incidents/{id}", incident)))
                .andExpect(jsonPath("$.assignedUnits", hasSize(0)));
    }

    @Test
    void missingStatusIs400() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        mvc.perform(asJson(dispatcher, patch("/api/units/{id}/status", unitId(dispatcher, "N-12")), Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.status").exists());
    }
}
