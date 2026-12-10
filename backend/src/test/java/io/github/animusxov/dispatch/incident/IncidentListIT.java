package io.github.animusxov.dispatch.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.animusxov.dispatch.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class IncidentListIT extends IntegrationTest {

    @Test
    void firstPageIsNewestFirstWithDefaultSize() throws Exception {
        JsonNode page = read(mvc.perform(as(token(DISPATCHER_NORTH), get("/api/incidents")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(30)))
                .andExpect(jsonPath("$.nextCursor").isEmpty())
                .andReturn());
        assertSortedNewestFirst(items(page));
    }

    @Test
    void keysetPagesAreStableAndDoNotOverlap() throws Exception {
        String token = token(DISPATCHER_NORTH);
        List<JsonNode> all = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            MockHttpServletRequestBuilder request = get("/api/incidents").param("size", "7");
            if (cursor != null) {
                request.param("cursor", cursor);
            }
            JsonNode page = read(mvc.perform(as(token, request)).andExpect(status().isOk()).andReturn());
            List<JsonNode> items = items(page);
            assertThat(items.size()).isLessThanOrEqualTo(7);
            all.addAll(items);
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            pages++;
            // While paging, a new incident arrives at the top: keyset pages must not shift.
            if (pages == 2) {
                createIncident(token, "OTHER", "P4", "1 Late Arrival Road", "");
            }
        } while (cursor != null);

        assertThat(pages).isEqualTo(5); // 30 seeded incidents / 7 per page
        assertThat(all).hasSize(30);
        Set<Long> ids = new HashSet<>();
        all.forEach(item -> ids.add(item.get("id").asLong()));
        assertThat(ids).as("no duplicates across pages").hasSize(30);
        assertSortedNewestFirst(all);
    }

    @Test
    void filtersByStatusPriorityAndType() throws Exception {
        String token = token(DISPATCHER_NORTH);
        JsonNode page = read(mvc.perform(as(token, get("/api/incidents")
                        .param("status", "NEW,DISPATCHED")
                        .param("priority", "P1,P2,P3,P4")))
                .andExpect(status().isOk()).andReturn());
        assertThat(items(page)).hasSize(6)
                .allSatisfy(i -> assertThat(i.get("status").asText()).isIn("NEW", "DISPATCHED"));

        JsonNode p1 = read(mvc.perform(as(token, get("/api/incidents").param("priority", "P1")))
                .andExpect(status().isOk()).andReturn());
        assertThat(items(p1)).isNotEmpty().allSatisfy(i -> assertThat(i.get("priority").asText()).isEqualTo("P1"));

        JsonNode fire = read(mvc.perform(as(token, get("/api/incidents").param("type", "FIRE")))
                .andExpect(status().isOk()).andReturn());
        assertThat(items(fire)).isNotEmpty().allSatisfy(i -> assertThat(i.get("type").asText()).isEqualTo("FIRE"));
    }

    @Test
    void searchesAddressAndDescriptionCaseInsensitively() throws Exception {
        String token = token(DISPATCHER_NORTH);
        createIncident(token, "THEFT", "P3", "77 Zebrawood Crescent", "Bike taken");
        createIncident(token, "THEFT", "P3", "2 Elm Court", "Witness saw a ZEBRAWOOD van");
        createIncident(token, "THEFT", "P3", "4 Elm Court", "Nothing to see");

        JsonNode page = read(mvc.perform(as(token, get("/api/incidents").param("q", "zebraWOOD")))
                .andExpect(status().isOk()).andReturn());
        assertThat(items(page)).hasSize(2);

        // LIKE wildcards in q are literal characters, not patterns.
        mvc.perform(as(token, get("/api/incidents").param("q", "%")))
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void filteredQueryPaginatesToo() throws Exception {
        String token = token(DISPATCHER_NORTH);
        for (int i = 0; i < 5; i++) {
            createIncident(token, "FIRE", "P1", i + " Quillfeather Lane", "");
        }
        JsonNode first = read(mvc.perform(as(token, get("/api/incidents")
                        .param("q", "quillfeather").param("status", "NEW").param("size", "3")))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.nextCursor").isString())
                .andReturn());
        JsonNode second = read(mvc.perform(as(token, get("/api/incidents")
                        .param("q", "quillfeather").param("status", "NEW").param("size", "3")
                        .param("cursor", first.get("nextCursor").asText())))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.nextCursor").isEmpty())
                .andReturn());
        Set<Long> ids = new HashSet<>();
        items(first).forEach(i -> ids.add(i.get("id").asLong()));
        items(second).forEach(i -> ids.add(i.get("id").asLong()));
        assertThat(ids).hasSize(5);
    }

    @Test
    void sizeIsCappedAt200() throws Exception {
        mvc.perform(as(token(DISPATCHER_NORTH), get("/api/incidents").param("size", "10000")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(30)));
    }

    @Test
    void invalidCursorOrFilterIs400() throws Exception {
        String token = token(DISPATCHER_NORTH);
        mvc.perform(as(token, get("/api/incidents").param("cursor", "garbage")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        mvc.perform(as(token, get("/api/incidents").param("status", "OPEN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void assignedUnitsAreIncludedInTheList() throws Exception {
        JsonNode page = read(mvc.perform(as(token(DISPATCHER_NORTH), get("/api/incidents")
                        .param("status", "DISPATCHED,ON_SCENE")))
                .andExpect(status().isOk()).andReturn());
        assertThat(items(page)).hasSize(5)
                .allSatisfy(i -> assertThat(i.get("assignedUnits")).hasSize(1));
    }

    private static List<JsonNode> items(JsonNode page) {
        List<JsonNode> items = new ArrayList<>();
        page.get("items").forEach(items::add);
        return items;
    }

    private static void assertSortedNewestFirst(List<JsonNode> items) {
        for (int i = 1; i < items.size(); i++) {
            Instant previous = Instant.parse(items.get(i - 1).get("createdAt").asText());
            Instant current = Instant.parse(items.get(i).get("createdAt").asText());
            long previousId = items.get(i - 1).get("id").asLong();
            long currentId = items.get(i).get("id").asLong();
            assertThat(current.isBefore(previous) || (current.equals(previous) && currentId < previousId))
                    .as("item %d sorted after item %d", i, i - 1)
                    .isTrue();
        }
    }
}
