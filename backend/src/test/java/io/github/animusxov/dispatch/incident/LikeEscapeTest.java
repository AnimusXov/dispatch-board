package io.github.animusxov.dispatch.incident;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LikeEscapeTest {

    @Test
    void escapesLikeWildcards() {
        assertThat(IncidentSearchRepositoryImpl.escapeLike("100%_a\\b")).isEqualTo("100\\%\\_a\\\\b");
        assertThat(IncidentSearchRepositoryImpl.escapeLike("oak street")).isEqualTo("oak street");
    }
}
