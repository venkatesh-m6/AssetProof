package com.assetproof.inspection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * One checklist line on an inspection work order (FR-011, SRS 9.1 InspectionChecklistItem).
 */
@Entity
@Table(name = "inspection_checklist_items")
@Getter
@Setter
public class ChecklistItem {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false)
    private UUID organisationId;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(nullable = false, length = 250)
    private String description;

    @Column(name = "is_required", nullable = false)
    private boolean required = true;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
