package io.github.animusxov.dispatch.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.animusxov.dispatch.support.IntegrationTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NotificationApiIT extends IntegrationTest {

    @Test
    void p1IncidentNotifiesTheAgency() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        long id = createIncident(dispatcher, "FIRE", "P1", "5 Mill Road", "Smoke").get("id").asLong();

        String officer = token(OFFICER_NORTH);
        JsonNode notification = awaitNotification(officer, "P1 FIRE at 5 Mill Road");
        assertThat(notification.get("priority").asText()).isEqualTo("P1");
        assertThat(notification.get("incidentId").asLong()).isEqualTo(id);
        assertThat(notification.get("read").asBoolean()).isFalse();

        // Another agency does not see it.
        assertThat(messages(token(DISPATCHER_SOUTH), false)).doesNotContain("P1 FIRE at 5 Mill Road");
    }

    @Test
    void lowPriorityIncidentDoesNotNotify() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        createIncident(dispatcher, "OTHER", "P4", "1 Quiet Lane", "");
        createIncident(dispatcher, "FIRE", "P2", "2 Loud Lane", "");

        awaitNotification(dispatcher, "P2 FIRE at 2 Loud Lane");
        assertThat(messages(dispatcher, false)).noneMatch(m -> m.contains("Quiet Lane"));
    }

    @Test
    void assignmentNotifiesTheUnitsOfficerOnly() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        long id = createIncident(dispatcher, "THEFT", "P3", "4 Elm Court", "").get("id").asLong();
        mvc.perform(asJson(dispatcher, post("/api/incidents/{id}/assignments", id),
                Map.of("unitId", unitId(dispatcher, "N-12")))).andExpect(status().isOk());

        String officer = token(OFFICER_NORTH);
        JsonNode personal = awaitNotification(officer, "N-12 assigned to");
        assertThat(personal.get("incidentId").asLong()).isEqualTo(id);
        assertThat(messages(dispatcher, false)).noneMatch(m -> m.startsWith("N-12 assigned to"));
    }

    @Test
    void closingNotifiesTheAgency() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        JsonNode created = createIncident(dispatcher, "OTHER", "P4", "9 Market Square", "");
        mvc.perform(asJson(dispatcher, patch("/api/incidents/{id}", created.get("id").asLong()),
                Map.of("status", "CLOSED", "version", 0))).andExpect(status().isOk());

        awaitNotification(dispatcher, created.get("number").asText() + " closed");
    }

    @Test
    void readStateIsPerUser() throws Exception {
        String dispatcher = token(DISPATCHER_NORTH);
        createIncident(dispatcher, "FIRE", "P1", "5 Mill Road", "");
        JsonNode notification = awaitNotification(dispatcher, "P1 FIRE at 5 Mill Road");
        long id = notification.get("id").asLong();

        mvc.perform(as(dispatcher, post("/api/notifications/{id}/read", id))).andExpect(status().isNoContent());
        mvc.perform(as(dispatcher, post("/api/notifications/{id}/read", id))).andExpect(status().isNoContent());

        assertThat(messages(dispatcher, true)).doesNotContain("P1 FIRE at 5 Mill Road");
        assertThat(messages(token(ADMIN_NORTH), true)).contains("P1 FIRE at 5 Mill Road");
        mvc.perform(as(token(DISPATCHER_SOUTH), post("/api/notifications/{id}/read", id)))
                .andExpect(status().isNotFound());
    }

    private JsonNode awaitNotification(String token, String messagePrefix) {
        return await().atMost(Duration.ofSeconds(10)).until(() -> {
            JsonNode list = read(mvc.perform(as(token, get("/api/notifications"))).andReturn());
            for (JsonNode n : list) {
                if (n.get("message").asText().startsWith(messagePrefix)) {
                    return n;
                }
            }
            return null;
        }, n -> n != null);
    }

    private List<String> messages(String token, boolean unreadOnly) throws Exception {
        JsonNode list = read(mvc.perform(as(token, get("/api/notifications").param("unreadOnly", String.valueOf(unreadOnly))))
                .andExpect(status().isOk()).andReturn());
        List<String> messages = new ArrayList<>();
        list.forEach(n -> messages.add(n.get("message").asText()));
        return messages;
    }
}
