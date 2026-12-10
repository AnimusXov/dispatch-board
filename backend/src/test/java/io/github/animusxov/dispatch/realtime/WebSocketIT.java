package io.github.animusxov.dispatch.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.animusxov.dispatch.support.IntegrationTest;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** Real STOMP client against the running server: authentication, tenancy and after-commit delivery. */
class WebSocketIT extends IntegrationTest {

    private WebSocketStompClient client;

    @BeforeEach
    void setUpClient() {
        client = new WebSocketStompClient(new StandardWebSocketClient());
        MappingJackson2MessageConverter converter = new MappingJackson2MessageConverter();
        converter.setObjectMapper(objectMapper);
        client.setMessageConverter(converter);
    }

    @AfterEach
    void stopClient() {
        client.stop();
    }

    @Test
    void receivesIncidentCreatedOnOwnAgencyTopic() throws Exception {
        String token = token(DISPATCHER_NORTH);
        RecordingHandler handler = new RecordingHandler();
        StompSession session = connect(token, handler).get(5, TimeUnit.SECONDS);
        BlockingQueue<JsonNode> messages = subscribe(session, "/topic/agency.1");
        awaitSubscriptionRegistered(session);

        JsonNode created = createIncident(token, "FIRE", "P3", "5 Mill Road", "Smoke");

        JsonNode message = nextOfType(messages, "INCIDENT_CREATED");
        assertThat(message.get("payload").get("id").asLong()).isEqualTo(created.get("id").asLong());
        assertThat(message.get("payload").get("number").asText()).isEqualTo(created.get("number").asText());
        assertThat(message.get("payload").get("status").asText()).isEqualTo("NEW");
        session.disconnect();
    }

    @Test
    void p1IncidentAlsoPushesNotification() throws Exception {
        String token = token(DISPATCHER_NORTH);
        StompSession session = connect(token, new RecordingHandler()).get(5, TimeUnit.SECONDS);
        BlockingQueue<JsonNode> messages = subscribe(session, "/topic/agency.1");
        awaitSubscriptionRegistered(session);

        createIncident(token, "FIRE", "P1", "5 Mill Road", "Smoke");

        JsonNode notification = nextOfType(messages, "NOTIFICATION");
        assertThat(notification.get("payload").get("message").asText()).isEqualTo("P1 FIRE at 5 Mill Road");
        assertThat(notification.get("payload").get("read").asBoolean()).isFalse();
        session.disconnect();
    }

    @Test
    void assignmentBroadcastsIncidentAndUnitUpdates() throws Exception {
        String token = token(DISPATCHER_NORTH);
        StompSession session = connect(token, new RecordingHandler()).get(5, TimeUnit.SECONDS);
        BlockingQueue<JsonNode> messages = subscribe(session, "/topic/agency.1");
        awaitSubscriptionRegistered(session);
        long id = createIncident(token, "OTHER", "P4", "1 Quiet Lane", "").get("id").asLong();
        long unit = unitId(token, "N-17");

        mvc.perform(asJson(token, post("/api/incidents/{id}/assignments", id), Map.of("unitId", unit)))
                .andExpect(status().isOk());

        JsonNode incident = nextOfType(messages, "INCIDENT_UPDATED");
        assertThat(incident.get("payload").get("status").asText()).isEqualTo("DISPATCHED");
        assertThat(incident.get("payload").get("version").asLong()).isEqualTo(1);
        JsonNode unitMessage = nextOfType(messages, "UNIT_UPDATED");
        assertThat(unitMessage.get("payload").get("status").asText()).isEqualTo("EN_ROUTE");
        assertThat(unitMessage.get("payload").get("incidentId").asLong()).isEqualTo(id);
        session.disconnect();
    }

    @Test
    void rolledBackChangeIsNotBroadcast() throws Exception {
        String token = token(DISPATCHER_NORTH);
        StompSession session = connect(token, new RecordingHandler()).get(5, TimeUnit.SECONDS);
        BlockingQueue<JsonNode> messages = subscribe(session, "/topic/agency.1");
        awaitSubscriptionRegistered(session);
        long id = createIncident(token, "OTHER", "P4", "1 Quiet Lane", "").get("id").asLong();
        nextOfType(messages, "INCIDENT_CREATED");

        // Stale version: the transaction rolls back, so nothing may be published.
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P1", "version", 7)))
                .andExpect(status().isConflict());
        // A later successful change proves the channel still works and is the first message we get.
        mvc.perform(asJson(token, patch("/api/incidents/{id}", id), Map.of("priority", "P3", "version", 0)))
                .andExpect(status().isOk());

        JsonNode next = messages.poll(5, TimeUnit.SECONDS);
        assertThat(next).isNotNull();
        assertThat(next.get("type").asText()).isEqualTo("INCIDENT_UPDATED");
        assertThat(next.get("payload").get("priority").asText()).isEqualTo("P3");
        session.disconnect();
    }

    @Test
    void subscribingToAnotherAgencysTopicIsRejected() throws Exception {
        String token = token(DISPATCHER_NORTH);
        RecordingHandler handler = new RecordingHandler();
        StompSession session = connect(token, handler).get(5, TimeUnit.SECONDS);
        BlockingQueue<JsonNode> messages = subscribe(session, "/topic/agency.2");

        await().atMost(Duration.ofSeconds(5)).until(() -> handler.error.get() != null || !session.isConnected());
        // The server answers with a STOMP ERROR frame and closes the connection.
        assertThat(handler.error.get()).isNotNull();
        await().atMost(Duration.ofSeconds(5)).until(() -> !session.isConnected());

        // Nothing from agency 2 leaks through.
        createIncident(token(DISPATCHER_SOUTH), "FIRE", "P1", "1 Valley Road", "");
        assertThat(messages.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void connectWithoutTokenIsRejected() {
        RecordingHandler handler = new RecordingHandler();
        CompletableFuture<StompSession> future = connect(null, handler);

        assertConnectionRejected(future, handler);
    }

    @Test
    void connectWithInvalidTokenIsRejected() {
        RecordingHandler handler = new RecordingHandler();
        CompletableFuture<StompSession> future = connect("not-a-jwt", handler);

        assertConnectionRejected(future, handler);
    }

    // ------------------------------------------------------------------ helpers

    private CompletableFuture<StompSession> connect(String token, RecordingHandler handler) {
        StompHeaders connectHeaders = new StompHeaders();
        if (token != null) {
            connectHeaders.add("Authorization", "Bearer " + token);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connectHeaders,
                handler);
    }

    private BlockingQueue<JsonNode> subscribe(StompSession session, String destination) {
        BlockingQueue<JsonNode> messages = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return JsonNode.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                messages.add((JsonNode) payload);
            }
        });
        return messages;
    }

    /**
     * SUBSCRIBE is asynchronous; a RECEIPT round trip would need receipts enabled on the simple
     * broker, so instead wait until the session is still healthy after a short grace period.
     */
    private static void awaitSubscriptionRegistered(StompSession session) throws InterruptedException {
        Thread.sleep(300);
        assertThat(session.isConnected()).isTrue();
    }

    private static JsonNode nextOfType(BlockingQueue<JsonNode> messages, String type) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            JsonNode message = messages.poll(500, TimeUnit.MILLISECONDS);
            if (message != null && type.equals(message.get("type").asText())) {
                return message;
            }
        }
        throw new AssertionError("No " + type + " message received");
    }

    private static void assertConnectionRejected(CompletableFuture<StompSession> future, RecordingHandler handler) {
        await().atMost(Duration.ofSeconds(5))
                .until(() -> future.isCompletedExceptionally() || handler.error.get() != null
                        || handler.transportError.get() != null);
        if (future.isDone() && !future.isCompletedExceptionally()) {
            StompSession session;
            try {
                session = future.get();
            } catch (InterruptedException | ExecutionException e) {
                throw new AssertionError(e);
            }
            await().atMost(Duration.ofSeconds(5)).until(() -> !session.isConnected());
            throw new AssertionError("Connection was accepted without a valid token");
        }
        assertThat(handler.connected.get()).isFalse();
    }

    private static final class RecordingHandler extends StompSessionHandlerAdapter {

        final AtomicReference<StompHeaders> error = new AtomicReference<>();
        final AtomicReference<Throwable> transportError = new AtomicReference<>();
        final AtomicReference<Boolean> connected = new AtomicReference<>(false);

        @Override
        public void afterConnected(StompSession session, StompHeaders connectedHeaders) {
            connected.set(true);
        }

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        /** Frames delivered to the session handler (not a subscription) are ERROR frames. */
        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            error.set(headers);
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            transportError.set(exception);
        }
    }

}
