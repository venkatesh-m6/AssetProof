package com.assetproof.workorder;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkOrderSubmissionRepository extends JpaRepository<WorkOrderRecords.Submission, UUID> {

    List<WorkOrderRecords.Submission> findByWorkOrderIdOrderBySubmittedAtAsc(UUID workOrderId);
}
