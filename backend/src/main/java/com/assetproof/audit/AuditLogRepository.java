package com.assetproof.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {

    Page<AuditLog> findByOrganisationIdAndAssetId(UUID organisationId, UUID assetId, Pageable pageable);

    @Query("""
            select a from AuditLog a
            where a.organisationId = :orgId and a.assetId = :assetId
              and a.entityType = 'WORK_ORDER' and a.entityId in :workOrderIds
            """)
    Page<AuditLog> findAssetHistoryForWorkOrders(@Param("orgId") UUID orgId,
                                                 @Param("assetId") UUID assetId,
                                                 @Param("workOrderIds") Collection<UUID> workOrderIds,
                                                 Pageable pageable);

    List<AuditLog> findByOrganisationIdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(UUID orgId, String entityType,
                                                                                    UUID entityId);
}
