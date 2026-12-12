package com.assetproof.workorder;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkOrderReviewRepository extends JpaRepository<WorkOrderRecords.Review, UUID> {

    List<WorkOrderRecords.Review> findByWorkOrderIdOrderByReviewedAtAsc(UUID workOrderId);
}
