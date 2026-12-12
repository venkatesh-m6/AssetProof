package com.assetproof.inspection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * The recorded result for a checklist item (FR-011). Every change is also written to the
 * audit log, so a FAIL stays visible in history even if the item is later re-recorded.
 */
@Entity
@Table(name = "inspection_results")
@Getter
@Setter
public class InspectionResult {

    public enum Value { PASS, FAIL, NOT_APPLICABLE }

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false)
    private UUID organisationId;

    @Column(name = "checklist_item_id", nullable = false)
    private UUID checklistItemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Value result;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;
}
