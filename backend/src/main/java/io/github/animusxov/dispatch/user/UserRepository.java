package io.github.animusxov.dispatch.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsername(String username);

    Optional<AppUser> findByIdAndAgencyId(Long id, Long agencyId);

    List<AppUser> findByAgencyIdAndUnitId(Long agencyId, Long unitId);
}
