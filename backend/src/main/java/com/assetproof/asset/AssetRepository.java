package com.assetproof.asset;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssetRepository extends JpaRepository<Asset, UUID>, JpaSpecificationExecutor<Asset> {

    Optional<Asset> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<Asset> findByOrganisationIdAndIdIn(UUID organisationId, Collection<UUID> ids);

    boolean existsByOrganisationIdAndAssetCodeIgnoreCase(UUID organisationId, String assetCode);

    boolean existsByOrganisationIdAndAssetCodeIgnoreCaseAndIdNot(UUID organisationId, String assetCode, UUID id);

    @Query("select distinct a.category from Asset a where a.organisationId = :orgId order by a.category")
    List<String> findCategories(@Param("orgId") UUID orgId);
}
