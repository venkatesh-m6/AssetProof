package com.assetproof.workorder;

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
 * Append-only records attached to a work order: progress notes, completion submissions
 * and review decisions. Keeping each as its own row preserves the full history when work
 * is returned, resubmitted or reopened (FR-014, BR-019).
 */
public final class WorkOrderRecords {

    private WorkOrderRecords() {
    }

    @Entity
    @Table(name = "work_order_notes")
    @Getter
    @Setter
    public static class Note {
        @Id
        private UUID id;
        @Column(name = "organisation_id", nullable = false)
        private UUID organisationId;
        @Column(name = "work_order_id", nullable = false)
        private UUID workOrderId;
        @Column(name = "author_id", nullable = false)
        private UUID authorId;
        @Column(nullable = false, columnDefinition = "text")
        private String note;
        @Column(name = "created_at", nullable = false)
        private Instant createdAt;
    }

    @Entity
    @Table(name = "work_order_submissions")
    @Getter
    @Setter
    public static class Submission {
        @Id
        private UUID id;
        @Column(name = "organisation_id", nullable = false)
        private UUID organisationId;
        @Column(name = "work_order_id", nullable = false)
        private UUID workOrderId;
        @Column(name = "submitted_by", nullable = false)
        private UUID submittedBy;
        @Column(name = "completion_notes", nullable = false, columnDefinition = "text")
        private String completionNotes;
        @Enumerated(EnumType.STRING)
        @Column(name = "inspection_outcome", length = 20)
        private WorkOrder.InspectionOutcome inspectionOutcome;
        @Column(name = "submitted_at", nullable = false)
        private Instant submittedAt;
    }

    @Entity
    @Table(name = "work_order_reviews")
    @Getter
    @Setter
    public static class Review {
        public enum Decision { APPROVED, RETURNED, REOPENED }

        @Id
        private UUID id;
        @Column(name = "organisation_id", nullable = false)
        private UUID organisationId;
        @Column(name = "work_order_id", nullable = false)
        private UUID workOrderId;
        @Column(name = "reviewer_id", nullable = false)
        private UUID reviewerId;
        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20)
        private Decision decision;
        @Column(columnDefinition = "text")
        private String comments;
        @Column(name = "reviewed_at", nullable = false)
        private Instant reviewedAt;
    }
}
