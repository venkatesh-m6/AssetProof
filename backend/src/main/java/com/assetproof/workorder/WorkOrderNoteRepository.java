package com.assetproof.workorder;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkOrderNoteRepository extends JpaRepository<WorkOrderRecords.Note, UUID> {

    List<WorkOrderRecords.Note> findByWorkOrderIdOrderByCreatedAtAsc(UUID workOrderId);
}
