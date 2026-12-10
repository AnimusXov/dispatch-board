package io.github.animusxov.dispatch.unit;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnitRepository extends JpaRepository<Unit, Long> {

    Optional<Unit> findByIdAndAgencyId(Long id, Long agencyId);

    List<Unit> findByAgencyIdOrderByCallSignAsc(Long agencyId);
}
