package com.assetproof.inspection;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    List<ChecklistItem> findByWorkOrderIdOrderBySortOrderAsc(UUID workOrderId);

    long countByWorkOrderId(UUID workOrderId);
}
