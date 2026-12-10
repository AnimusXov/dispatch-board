package io.github.animusxov.dispatch.incident;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, Long>, IncidentSearchRepository {

    /** Every lookup is scoped by agency: an id from another agency simply is not found. */
    @EntityGraph(attributePaths = "createdBy")
    Optional<Incident> findByIdAndAgencyId(Long id, Long agencyId);

    boolean existsByIdAndAgencyId(Long id, Long agencyId);
}
