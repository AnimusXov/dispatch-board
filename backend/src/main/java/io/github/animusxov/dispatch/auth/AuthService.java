package io.github.animusxov.dispatch.auth;

import io.github.animusxov.dispatch.agency.Agency;
import io.github.animusxov.dispatch.agency.AgencyRepository;
import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import io.github.animusxov.dispatch.security.CurrentUser;
import io.github.animusxov.dispatch.security.JwtTokenService;
import io.github.animusxov.dispatch.user.AppUser;
import io.github.animusxov.dispatch.user.UserRepository;
import java.util.Optional;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final AgencyRepository agencies;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    /** Compared against when the username does not exist, so both failures take the same time. */
    private final String dummyHash;

    public AuthService(UserRepository users, AgencyRepository agencies, PasswordEncoder passwordEncoder,
                       JwtTokenService tokens) {
        this.users = users;
        this.agencies = agencies;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.dummyHash = passwordEncoder.encode("timing-equaliser");
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        Optional<AppUser> user = users.findByUsername(request.username());
        String hash = user.map(AppUser::getPasswordHash).orElse(dummyHash);
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !matches) {
            throw new BadCredentialsException("Invalid username or password");
        }
        return new LoginResponse(tokens.issue(user.get()), toDto(user.get()));
    }

    @Transactional(readOnly = true)
    public UserDto me(CurrentUser currentUser) {
        AppUser user = users.findByIdAndAgencyId(currentUser.id(), currentUser.agencyId())
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "User no longer exists"));
        return toDto(user);
    }

    private UserDto toDto(AppUser user) {
        Agency agency = agencies.findById(user.getAgencyId()).orElseThrow();
        return new UserDto(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole(),
                agency.getId(), agency.getName(), user.getUnitId());
    }
}
