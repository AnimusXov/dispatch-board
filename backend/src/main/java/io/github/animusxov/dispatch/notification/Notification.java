package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.incident.Priority;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agency_id", nullable = false, updatable = false)
    private Long agencyId;

    @Column(name = "recipient_user_id", updatable = false)
    private Long recipientUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2, updatable = false)
    private Priority priority;

    @Column(nullable = false, length = 500, updatable = false)
    private String message;

    @Column(name = "incident_id", updatable = false)
    private Long incidentId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
    }

    Notification(NotificationRequest request, Instant now) {
        this.agencyId = request.agencyId();
        this.recipientUserId = request.recipientUserId();
        this.priority = request.priority();
        this.message = request.message().length() > 500 ? request.message().substring(0, 500) : request.message();
        this.incidentId = request.incidentId();
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getAgencyId() {
        return agencyId;
    }

    public Long getRecipientUserId() {
        return recipientUserId;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getMessage() {
        return message;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
