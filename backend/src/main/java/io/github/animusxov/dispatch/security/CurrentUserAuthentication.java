package io.github.animusxov.dispatch.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Authentication whose principal is a {@link CurrentUser}; authority is {@code ROLE_<role>}. */
public class CurrentUserAuthentication extends AbstractAuthenticationToken {

    private final CurrentUser user;

    public CurrentUserAuthentication(CurrentUser user) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
        this.user = user;
        setAuthenticated(true);
    }

    @Override
    public CurrentUser getPrincipal() {
        return user;
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public String getName() {
        return user.username();
    }
}
