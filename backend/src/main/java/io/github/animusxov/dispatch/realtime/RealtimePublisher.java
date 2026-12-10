package io.github.animusxov.dispatch.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/** Sends messages to an agency's topic on the in-memory STOMP broker. */
@Component
public class RealtimePublisher {

    private static final Logger log = LoggerFactory.getLogger(RealtimePublisher.class);

    private final SimpMessagingTemplate messaging;

    public RealtimePublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    /** Best effort: a failed broadcast is logged and never fails the business operation. */
    public void publish(long agencyId, RealtimeMessageType type, Object payload) {
        try {
            messaging.convertAndSend(AgencyTopics.forAgency(agencyId), new RealtimeMessage(type, payload));
        } catch (MessagingException e) {
            log.warn("Could not broadcast {} to agency {}", type, agencyId, e);
        }
    }
}
