package io.github.animusxov.dispatch.security;

import io.github.animusxov.dispatch.config.AppProperties;
import io.github.animusxov.dispatch.user.AppUser;
import io.github.animusxov.dispatch.user.Role;
import java.time.Clock;
import java.time.Instant;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Issues HS256 tokens on login and maps validated tokens back to a {@link CurrentUser}. */
@Service
public class JwtTokenService implements Converter<Jwt, CurrentUserAuthentication> {

    static final String CLAIM_USER_ID = "uid";
    static final String CLAIM_AGENCY_ID = "agencyId";
    static final String CLAIM_ROLE = "role";
    static final String CLAIM_UNIT_ID = "unitId";

    private final JwtEncoder encoder;
    private final AppProperties.Jwt settings;
    private final Clock clock;

    public JwtTokenService(JwtEncoder encoder, AppProperties properties, Clock clock) {
        this.encoder = encoder;
        this.settings = properties.jwt();
        this.clock = clock;
    }

    public String issue(AppUser user) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(settings.issuer())
                .subject(user.getUsername())
                .issuedAt(now)
                .expiresAt(now.plus(settings.ttl()))
                .claim(CLAIM_USER_ID, user.getId())
                .claim(CLAIM_AGENCY_ID, user.getAgencyId())
                .claim(CLAIM_ROLE, user.getRole().name());
        if (user.getUnitId() != null) {
            claims.claim(CLAIM_UNIT_ID, user.getUnitId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    /** Used by the resource server (HTTP) and the STOMP CONNECT interceptor (WebSocket). */
    @Override
    public CurrentUserAuthentication convert(Jwt jwt) {
        Object unit = jwt.getClaim(CLAIM_UNIT_ID);
        CurrentUser user = new CurrentUser(
                ((Number) jwt.getClaim(CLAIM_USER_ID)).longValue(),
                jwt.getSubject(),
                ((Number) jwt.getClaim(CLAIM_AGENCY_ID)).longValue(),
                Role.valueOf(jwt.getClaimAsString(CLAIM_ROLE)),
                unit == null ? null : ((Number) unit).longValue());
        return new CurrentUserAuthentication(user);
    }
}
