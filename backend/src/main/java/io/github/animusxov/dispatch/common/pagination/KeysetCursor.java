package io.github.animusxov.dispatch.common.pagination;

import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/**
 * Position in a list sorted by {@code (timestamp DESC, id DESC)}: the last row of the previous
 * page. Clients get it as an opaque URL-safe base64 string and must not interpret it; the
 * {@code v1} prefix leaves room to change the format later.
 */
public record KeysetCursor(Instant timestamp, long id) {

    private static final String VERSION = "v1";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    public KeysetCursor {
        if (timestamp == null) {
            throw new IllegalArgumentException("timestamp is required");
        }
    }

    public String encode() {
        String raw = VERSION + '|' + timestamp + '|' + id;
        return ENCODER.encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @return the decoded cursor, or {@code null} when {@code value} is null or blank (first page)
     * @throws ApiException {@link ErrorCode#INVALID_CURSOR} if the value was not produced by {@link #encode()}
     */
    public static KeysetCursor decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            String raw = new String(DECODER.decode(value), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|");
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                throw invalid();
            }
            return new KeysetCursor(Instant.parse(parts[1]), Long.parseLong(parts[2]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.INVALID_CURSOR, "cursor is not valid");
    }
}
