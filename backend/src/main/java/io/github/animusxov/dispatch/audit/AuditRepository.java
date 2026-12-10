package io.github.animusxov.dispatch.audit;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Deliberately extends {@link Repository} rather than JpaRepository: the log only offers insert
 * and read methods, there is no delete or bulk update to call by mistake.
 */
public interface AuditRepository extends Repository<AuditEntry, Long> {

    AuditEntry save(AuditEntry entry);

    List<AuditEntry> findByAgencyIdAndEntityTypeAndEntityIdOrderByIdAsc(
            Long agencyId, AuditEntityType entityType, Long entityId);

    @Query("""
            select a from AuditEntry a
            where a.agencyId = :agencyId
            order by a.at desc, a.id desc
            """)
    List<AuditEntry> findFirstPage(@Param("agencyId") Long agencyId, Limit limit);

    /** Keyset page after {@code (at, id)}; the redundant {@code at <= :at} lets the index seek. */
    @Query("""
            select a from AuditEntry a
            where a.agencyId = :agencyId
              and a.at <= :at
              and (a.at < :at or a.id < :id)
            order by a.at desc, a.id desc
            """)
    List<AuditEntry> findPageAfter(@Param("agencyId") Long agencyId, @Param("at") Instant at,
                                   @Param("id") Long id, Limit limit);
}
