package io.github.animusxov.dispatch.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Application settings under the {@code app.*} prefix.
 *
 * @param jwt            token signing settings
 * @param allowedOrigins browser origins allowed for CORS and the WebSocket handshake
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(@Valid @NotNull Jwt jwt, @NotEmpty List<String> allowedOrigins) {

    /**
     * @param secret base64-encoded HMAC key, at least 256 bits once decoded
     * @param ttl    token lifetime
     * @param issuer value of the {@code iss} claim
     */
    public record Jwt(@NotBlank String secret, @NotNull Duration ttl, @NotBlank String issuer) {
    }
}
