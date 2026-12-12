package com.assetproof.maintenance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MaintenanceScheduleRepository extends JpaRepository<MaintenanceSchedule, UUID>,
        JpaSpecificationExecutor<MaintenanceSchedule> {

    Optional<MaintenanceSchedule> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<MaintenanceSchedule> findByOrganisationIdAndAssetIdOrderByName(UUID organisationId, UUID assetId);

    List<MaintenanceSchedule> findByAssetIdAndStatus(UUID assetId, MaintenanceSchedule.Status status);

    /**
     * Candidate schedules for generation. The date bound is one day ahead of UTC so schedules in
     * time zones east of UTC are included; the exact local-date check happens per schedule.
     */
    @Query("select s.id from MaintenanceSchedule s where s.status = :status and s.nextDueDate <= :latest")
    List<UUID> findDueCandidateIds(@Param("status") MaintenanceSchedule.Status status,
                                   @Param("latest") LocalDate latest);

    /** Row lock so concurrent scheduler runs (or instances) never process the same schedule at once. */
    @Query(value = "select * from maintenance_schedules where id = :id for update skip locked", nativeQuery = true)
    Optional<MaintenanceSchedule> lockForGeneration(@Param("id") UUID id);
}
