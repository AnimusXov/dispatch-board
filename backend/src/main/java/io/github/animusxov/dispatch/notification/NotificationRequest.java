package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.incident.Priority;

/**
 * Something worth telling people about. Services publish it as an application event inside their
 * transaction; it reaches the {@link NotificationDispatcher} only after that transaction commits.
 *
 * @param recipientUserId null for everyone in the agency, otherwise a single user
 */
public record NotificationRequest(long agencyId, Long recipientUserId, Priority priority, String message,
                                  Long incidentId) {

    public static NotificationRequest forAgency(long agencyId, Priority priority, String message, Long incidentId) {
        return new NotificationRequest(agencyId, null, priority, message, incidentId);
    }

    public static NotificationRequest forUser(long agencyId, long userId, Priority priority, String message,
                                              Long incidentId) {
        return new NotificationRequest(agencyId, userId, priority, message, incidentId);
    }
}
