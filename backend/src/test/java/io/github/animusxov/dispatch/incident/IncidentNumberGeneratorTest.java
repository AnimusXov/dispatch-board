package io.github.animusxov.dispatch.incident;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IncidentNumberGeneratorTest {

    @Test
    void padsSequenceToSixDigits() {
        assertThat(IncidentNumberGenerator.format(2026, 123)).isEqualTo("INC-2026-000123");
    }

    @Test
    void keepsSequencesBeyondSixDigits() {
        assertThat(IncidentNumberGenerator.format(2027, 1_000_001)).isEqualTo("INC-2027-1000001");
    }
}
