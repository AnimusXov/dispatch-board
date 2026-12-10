package io.github.animusxov.dispatch.audit;

import java.time.Instant;

public record AuditEntryDto(long id, Instant at, String actor, AuditAction action, AuditEntityType entityType,
                            long entityId, String details) {

    static AuditEntryDto from(AuditEntry entry) {
        return new AuditEntryDto(entry.getId(), entry.getAt(), entry.getActor(), entry.getAction(),
                entry.getEntityType(), entry.getEntityId(), entry.getDetails());
    }
}
