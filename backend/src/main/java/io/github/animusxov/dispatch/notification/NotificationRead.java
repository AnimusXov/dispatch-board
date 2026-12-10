package io.github.animusxov.dispatch.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/** Marks a notification as read by one user. Read state is per user, not per notification. */
@Entity
@Table(name = "notification_reads")
public class NotificationRead {

    @EmbeddedId
    private Key id;

    @Column(name = "read_at", nullable = false)
    private Instant readAt;

    protected NotificationRead() {
    }

    @Embeddable
    public record Key(@Column(name = "notification_id") Long notificationId,
                      @Column(name = "user_id") Long userId) implements Serializable {
    }

    public Key getId() {
        return id;
    }

    public Instant getReadAt() {
        return readAt;
    }
}
