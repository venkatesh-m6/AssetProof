package com.assetproof.location;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LocationRepository extends JpaRepository<Location, UUID> {

    Optional<Location> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<Location> findByOrganisationIdOrderByName(UUID organisationId);

    List<Location> findByOrganisationIdAndIdInOrderByName(UUID organisationId, Collection<UUID> ids);

    boolean existsByOrganisationIdAndNameIgnoreCase(UUID organisationId, String name);

    boolean existsByOrganisationIdAndNameIgnoreCaseAndIdNot(UUID organisationId, String name, UUID id);
}
