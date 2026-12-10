package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.incident.Priority;
import java.time.Instant;

public record NotificationDto(long id, Priority priority, String message, Long incidentId, Instant createdAt,
                              boolean read) {
}
