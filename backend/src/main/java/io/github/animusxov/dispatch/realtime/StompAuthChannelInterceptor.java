package io.github.animusxov.dispatch.realtime;

import io.github.animusxov.dispatch.security.CurrentUser;
import io.github.animusxov.dispatch.security.CurrentUserAuthentication;
import io.github.animusxov.dispatch.security.JwtTokenService;
import java.security.Principal;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Authenticates and authorises STOMP frames on the inbound channel:
 * <ul>
 *   <li>CONNECT must carry {@code Authorization: Bearer <jwt>}; the validated user is attached to
 *       the session;</li>
 *   <li>SUBSCRIBE is allowed only to the caller's own {@code /topic/agency.{agencyId}};</li>
 *   <li>SEND is refused: clients only listen, all changes go through the REST API.</li>
 * </ul>
 * Throwing here makes Spring answer with a STOMP ERROR frame and close the connection.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String BEARER = "Bearer ";

    private final JwtDecoder jwtDecoder;
    private final JwtTokenService tokenService;

    public StompAuthChannelInterceptor(JwtDecoder jwtDecoder, JwtTokenService tokenService) {
        this.jwtDecoder = jwtDecoder;
        this.tokenService = tokenService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            accessor.setUser(authenticate(accessor.getFirstNativeHeader("Authorization")));
        } else if (command == StompCommand.SUBSCRIBE) {
            CurrentUser user = currentUser(accessor.getUser());
            String allowed = AgencyTopics.forAgency(user.agencyId());
            if (!allowed.equals(accessor.getDestination())) {
                throw new AccessDeniedException("Subscription to " + accessor.getDestination() + " is not allowed");
            }
        } else if (command == StompCommand.SEND) {
            throw new AccessDeniedException("Sending messages is not supported");
        }
        return message;
    }

    private CurrentUserAuthentication authenticate(String header) {
        if (header == null || !header.startsWith(BEARER)) {
            throw new AuthenticationCredentialsNotFoundException("Missing bearer token");
        }
        try {
            return tokenService.convert(jwtDecoder.decode(header.substring(BEARER.length()).trim()));
        } catch (JwtException e) {
            throw new BadCredentialsException("Invalid token", e);
        }
    }

    private static CurrentUser currentUser(Principal principal) {
        if (principal instanceof CurrentUserAuthentication authentication) {
            return authentication.getPrincipal();
        }
        throw new AuthenticationCredentialsNotFoundException("Not authenticated");
    }
}
