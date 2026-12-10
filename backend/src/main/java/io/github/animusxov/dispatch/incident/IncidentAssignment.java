package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.unit.Unit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A unit working an incident. Rows are never deleted: releasing sets {@code releasedAt}, so the
 * history of who attended what is kept. A partial unique index allows one active row per unit.
 */
@Entity
@Table(name = "incident_assignments")
public class IncidentAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agency_id", nullable = false, updatable = false)
    private Long agencyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false, updatable = false)
    private Unit unit;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    @Column(name = "assigned_by", nullable = false, updatable = false)
    private Long assignedBy;

    @Column(name = "released_at")
    private Instant releasedAt;

    protected IncidentAssignment() {
    }

    public IncidentAssignment(Incident incident, Unit unit, Long assignedBy, Instant now) {
        this.agencyId = incident.getAgencyId();
        this.incident = incident;
        this.unit = unit;
        this.assignedBy = assignedBy;
        this.assignedAt = now;
    }

    public void release(Instant now) {
        if (releasedAt == null) {
            releasedAt = now;
        }
    }

    public boolean isActive() {
        return releasedAt == null;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public Unit getUnit() {
        return unit;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }
}
