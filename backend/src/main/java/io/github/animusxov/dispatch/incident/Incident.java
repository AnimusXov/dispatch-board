package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.common.error.ErrorCode;
import io.github.animusxov.dispatch.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agency_id", nullable = false, updatable = false)
    private Long agencyId;

    @Column(nullable = false, updatable = false, length = 30)
    private String number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status;

    @Column(nullable = false, length = 200)
    private String address;

    @Column(nullable = false, length = 2000)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private AppUser createdBy;

    /** Optimistic lock: clients send it back on PATCH; a mismatch means a lost update. */
    @Version
    private long version;

    protected Incident() {
    }

    public Incident(Long agencyId, String number, IncidentType type, Priority priority, String address,
                    String description, AppUser createdBy, Instant now) {
        this.agencyId = agencyId;
        this.number = number;
        this.type = type;
        this.priority = priority;
        this.status = IncidentStatus.NEW;
        this.address = address;
        this.description = description == null ? "" : description;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Moves the incident to {@code target}.
     *
     * @return true if the status changed, false if it already was {@code target}
     * @throws ApiException {@link ErrorCode#INVALID_TRANSITION} if the lifecycle does not allow the move
     */
    public boolean changeStatus(IncidentStatus target, Instant now) {
        if (status == target) {
            return false;
        }
        if (!status.canTransitionTo(target)) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "Cannot change incident status from " + status + " to " + target);
        }
        status = target;
        touch(now);
        return true;
    }

    public void changePriority(Priority newPriority, Instant now) {
        priority = newPriority;
        touch(now);
    }

    public void changeType(IncidentType newType, Instant now) {
        type = newType;
        touch(now);
    }

    public void changeAddress(String newAddress, Instant now) {
        address = newAddress;
        touch(now);
    }

    public void changeDescription(String newDescription, Instant now) {
        description = newDescription;
        touch(now);
    }

    /**
     * Records that something about the incident changed (e.g. its units). Updating the row also
     * bumps {@link #version}, so clients holding an older copy get {@code STALE_VERSION}.
     */
    public void touch(Instant now) {
        // Strictly increasing, so the row is always dirty and the version always moves, even when
        // two changes fall into the same millisecond.
        updatedAt = updatedAt == null || now.isAfter(updatedAt) ? now : updatedAt.plusMillis(1);
    }

    public Long getId() {
        return id;
    }

    public Long getAgencyId() {
        return agencyId;
    }

    public String getNumber() {
        return number;
    }

    public IncidentType getType() {
        return type;
    }

    public Priority getPriority() {
        return priority;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public String getAddress() {
        return address;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public AppUser getCreatedBy() {
        return createdBy;
    }

    public long getVersion() {
        return version;
    }
}
