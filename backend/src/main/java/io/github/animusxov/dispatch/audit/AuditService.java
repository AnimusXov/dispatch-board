package io.github.animusxov.dispatch.audit;

import io.github.animusxov.dispatch.common.TimeSource;
import io.github.animusxov.dispatch.common.pagination.KeysetCursor;
import io.github.animusxov.dispatch.common.pagination.PageResponse;
import io.github.animusxov.dispatch.common.pagination.PageSize;
import io.github.animusxov.dispatch.security.CurrentUser;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and reads the append-only audit log. {@link #record} requires an existing transaction,
 * so an entry is committed together with the change it describes, or not at all.
 */
@Service
public class AuditService {

    private final AuditRepository repository;
    private final TimeSource time;

    public AuditService(AuditRepository repository, TimeSource time) {
        this.repository = repository;
        this.time = time;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(CurrentUser actor, AuditAction action, AuditEntityType entityType, long entityId,
                       String details) {
        repository.save(new AuditEntry(actor.agencyId(), time.now(), actor.username(), action, entityType,
                entityId, details == null ? "" : details));
    }

    /** Entries for one entity, oldest first. Callers check the entity belongs to the agency. */
    @Transactional(readOnly = true)
    public List<AuditEntryDto> forEntity(long agencyId, AuditEntityType entityType, long entityId) {
        return repository.findByAgencyIdAndEntityTypeAndEntityIdOrderByIdAsc(agencyId, entityType, entityId)
                .stream()
                .map(AuditEntryDto::from)
                .toList();
    }

    /** The agency-wide log, newest first, keyset-paginated. */
    @Transactional(readOnly = true)
    public PageResponse<AuditEntryDto> agencyLog(CurrentUser user, String cursor, Integer size) {
        int pageSize = PageSize.clamp(size);
        KeysetCursor after = KeysetCursor.decode(cursor);
        Limit limit = Limit.of(pageSize + 1);
        List<AuditEntry> rows = after == null
                ? repository.findFirstPage(user.agencyId(), limit)
                : repository.findPageAfter(user.agencyId(), after.timestamp(), after.id(), limit);
        String next = null;
        if (rows.size() > pageSize) {
            rows = rows.subList(0, pageSize);
            AuditEntry last = rows.get(pageSize - 1);
            next = new KeysetCursor(last.getAt(), last.getId()).encode();
        }
        return new PageResponse<>(rows.stream().map(AuditEntryDto::from).toList(), next);
    }
}
