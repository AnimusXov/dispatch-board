package io.github.animusxov.dispatch.incident;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentAssignmentRepository extends JpaRepository<IncidentAssignment, Long> {

    /** Active assignments for a page of incidents in one query (no N+1), units fetched. */
    @Query("""
            select a from IncidentAssignment a
            join fetch a.unit
            where a.incident.id in :incidentIds and a.releasedAt is null
            order by a.assignedAt, a.id
            """)
    List<IncidentAssignment> findActiveByIncidentIds(@Param("incidentIds") Collection<Long> incidentIds);

    @Query("""
            select a from IncidentAssignment a
            join fetch a.unit
            where a.incident.id = :incidentId and a.releasedAt is null
            order by a.assignedAt, a.id
            """)
    List<IncidentAssignment> findActiveByIncidentId(@Param("incidentId") Long incidentId);

    @Query("""
            select a from IncidentAssignment a
            join fetch a.incident
            where a.unit.id = :unitId and a.releasedAt is null
            """)
    Optional<IncidentAssignment> findActiveByUnitId(@Param("unitId") Long unitId);

    @Query("""
            select a from IncidentAssignment a
            join fetch a.incident
            where a.agencyId = :agencyId and a.releasedAt is null
            """)
    List<IncidentAssignment> findActiveByAgencyId(@Param("agencyId") Long agencyId);
}
