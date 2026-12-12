package com.assetproof.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<User> findByOrganisationIdAndIdIn(UUID organisationId, Collection<UUID> ids);

    long countByOrganisationIdAndRoleAndStatus(UUID organisationId, Role role, User.Status status);

    @Query("""
            select u from User u
            where u.organisationId = :orgId and u.role = :role and u.status = :status
              and exists (select ul from UserLocation ul where ul.userId = u.id and ul.locationId = :locationId)
            order by u.fullName
            """)
    List<User> findByRoleStatusAndLocation(@Param("orgId") UUID orgId, @Param("role") Role role,
                                           @Param("status") User.Status status, @Param("locationId") UUID locationId);
}
