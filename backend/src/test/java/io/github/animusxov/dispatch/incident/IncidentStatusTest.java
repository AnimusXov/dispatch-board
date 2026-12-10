package io.github.animusxov.dispatch.incident;

import static io.github.animusxov.dispatch.incident.IncidentStatus.CLOSED;
import static io.github.animusxov.dispatch.incident.IncidentStatus.DISPATCHED;
import static io.github.animusxov.dispatch.incident.IncidentStatus.NEW;
import static io.github.animusxov.dispatch.incident.IncidentStatus.ON_SCENE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class IncidentStatusTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"NEW, DISPATCHED", "DISPATCHED, ON_SCENE", "ON_SCENE, CLOSED", "NEW, CLOSED", "DISPATCHED, CLOSED"})
    void allowsContractTransitions(IncidentStatus from, IncidentStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "NEW, ON_SCENE",
            "DISPATCHED, NEW",
            "ON_SCENE, NEW", "ON_SCENE, DISPATCHED",
            "CLOSED, NEW", "CLOSED, DISPATCHED", "CLOSED, ON_SCENE"})
    void rejectsEverythingElse(IncidentStatus from, IncidentStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @Test
    void exactlyFiveTransitionsExist() {
        long allowed = EnumSet.allOf(IncidentStatus.class).stream()
                .mapToLong(from -> from.allowedTargets().size())
                .sum();
        assertThat(allowed).isEqualTo(5);
        assertThat(CLOSED.allowedTargets()).isEmpty();
        assertThat(NEW.allowedTargets()).isEqualTo(Set.of(DISPATCHED, CLOSED));
    }

    @Test
    void noStatusTransitionsToItself() {
        for (IncidentStatus status : IncidentStatus.values()) {
            assertThat(status.canTransitionTo(status)).as(status.name()).isFalse();
        }
    }

    @Test
    void incidentRejectsInvalidMoveWithInvalidTransitionCode() {
        Incident incident = new Incident(1L, "INC-2026-000001", IncidentType.FIRE, Priority.P1, "5 Mill Road",
                "Smoke", null, Instant.parse("2026-12-10T10:00:00Z"));

        assertThatThrownBy(() -> incident.changeStatus(ON_SCENE, Instant.now()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo(ErrorCode.INVALID_TRANSITION);
        assertThat(incident.getStatus()).isEqualTo(NEW);
    }

    @Test
    void incidentWalksTheHappyPathAndTreatsSameStatusAsNoOp() {
        Instant start = Instant.parse("2026-12-10T10:00:00Z");
        Incident incident = new Incident(1L, "INC-2026-000001", IncidentType.FIRE, Priority.P1, "5 Mill Road",
                "Smoke", null, start);

        assertThat(incident.changeStatus(NEW, start.plusSeconds(1))).isFalse();
        assertThat(incident.getUpdatedAt()).isEqualTo(start);
        assertThat(incident.changeStatus(DISPATCHED, start.plusSeconds(2))).isTrue();
        assertThat(incident.changeStatus(ON_SCENE, start.plusSeconds(3))).isTrue();
        assertThat(incident.changeStatus(CLOSED, start.plusSeconds(4))).isTrue();
        assertThat(incident.getUpdatedAt()).isEqualTo(start.plusSeconds(4));
    }
}
