package com.assetproof.workorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, UUID>, JpaSpecificationExecutor<WorkOrder> {

    Optional<WorkOrder> findByIdAndOrganisationId(UUID id, UUID organisationId);

    boolean existsByScheduleIdAndStatusIn(UUID scheduleId, Collection<WorkOrderStatus> statuses);

    boolean existsByScheduleIdAndScheduledOccurrenceDate(UUID scheduleId, LocalDate occurrenceDate);

    List<WorkOrder> findByOriginWorkOrderIdOrderByCreatedAtAsc(UUID originWorkOrderId);

    @Query("select w.id from WorkOrder w where w.assetId = :assetId and w.assignedTo = :userId")
    List<UUID> findIdsByAssetIdAndAssignedTo(@Param("assetId") UUID assetId, @Param("userId") UUID userId);

    @Query(value = "select nextval('work_order_number_seq')", nativeQuery = true)
    Long nextWorkOrderNumber();

    /** Keeps outstanding work at the asset's location if an asset is moved. */
    @Modifying
    @Query("""
            update WorkOrder w set w.locationId = :locationId
            where w.assetId = :assetId and w.status in :statuses
            """)
    int moveOutstandingWork(@Param("assetId") UUID assetId, @Param("locationId") UUID locationId,
                            @Param("statuses") Collection<WorkOrderStatus> statuses);
}
