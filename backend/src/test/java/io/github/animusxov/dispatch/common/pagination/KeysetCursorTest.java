package io.github.animusxov.dispatch.common.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KeysetCursorTest {

    @Test
    void roundTripsTimestampAndId() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-10T14:03:21.512Z"), 123L);

        assertThat(KeysetCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void keepsMicrosecondPrecision() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-10T14:03:21.512345Z"), 9L);

        assertThat(KeysetCursor.decode(cursor.encode()).timestamp()).isEqualTo(cursor.timestamp());
    }

    @Test
    void isUrlSafeAndOpaque() {
        String encoded = new KeysetCursor(Instant.parse("2026-12-10T14:03:21.512Z"), Long.MAX_VALUE).encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
        assertThat(encoded).doesNotContain("2026");
    }

    @Test
    void blankMeansFirstPage() {
        assertThat(KeysetCursor.decode(null)).isNull();
        assertThat(KeysetCursor.decode("  ")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-base64!", "Zm9v", "djF8bm90LWEtZGF0ZXwx", "djJ8MjAyNi0xMi0xMFQxNDowMzoyMVp8MQ"})
    void rejectsGarbage(String value) {
        assertThatThrownBy(() -> KeysetCursor.decode(value))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo(ErrorCode.INVALID_CURSOR);
    }

    @Test
    void rejectsNonNumericId() {
        String raw = "v1|2026-12-10T14:03:21Z|abc";
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> KeysetCursor.decode(value)).isInstanceOf(ApiException.class);
    }
}
