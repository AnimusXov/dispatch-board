package io.github.animusxov.dispatch.unit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/** A patrol unit (car, crew) identified by its call sign, e.g. {@code N-12}. */
@Entity
@Table(name = "units")
public class Unit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agency_id", nullable = false, updatable = false)
    private Long agencyId;

    @Column(name = "call_sign", nullable = false, length = 20)
    private String callSign;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UnitStatus status;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Guards against two dispatchers grabbing the same unit at once. */
    @Version
    private long version;

    protected Unit() {
    }

    /** @return true if the status actually changed */
    public boolean changeStatus(UnitStatus newStatus, Instant now) {
        if (status == newStatus) {
            return false;
        }
        status = newStatus;
        updatedAt = now;
        return true;
    }

    public boolean isAvailable() {
        return status == UnitStatus.AVAILABLE;
    }

    public Long getId() {
        return id;
    }

    public Long getAgencyId() {
        return agencyId;
    }

    public String getCallSign() {
        return callSign;
    }

    public UnitStatus getStatus() {
        return status;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
