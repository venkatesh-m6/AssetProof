package com.assetproof.inspection;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InspectionResultRepository extends JpaRepository<InspectionResult, UUID> {

    List<InspectionResult> findByChecklistItemIdIn(Collection<UUID> checklistItemIds);

    Optional<InspectionResult> findByChecklistItemId(UUID checklistItemId);
}
