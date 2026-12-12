package com.assetproof.workorder;

import com.assetproof.audit.AuditController;
import com.assetproof.inspection.InspectionResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Request and response contracts for work orders, shared by REST and MCP.
 */
public final class WorkOrderDtos {

    private WorkOrderDtos() {
    }

    public record ChecklistItemInput(@NotBlank @Size(max = 250) String description, Boolean required) {
    }

    public record CreateRequest(@NotNull UUID assetId,
                                @NotNull WorkType workType,
                                @NotBlank @Size(max = 200) String title,
                                @Size(max = 5000) String description,
                                @NotNull Priority priority,
                                @NotNull LocalDate dueDate,
                                UUID assignedTo,
                                @Valid @Size(max = 100) List<ChecklistItemInput> checklistItems) {
    }

    public record UpdateRequest(@NotBlank @Size(max = 200) String title,
                                @Size(max = 5000) String description,
                                @NotNull Priority priority,
                                @NotNull LocalDate dueDate) {
    }

    public record AssignRequest(@NotNull UUID technicianId) {
    }

    public record NoteRequest(@NotBlank @Size(max = 5000) String note) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 2000) String reason) {
    }

    public record ResultInput(@NotNull UUID checklistItemId, @NotNull InspectionResult.Value result,
                              @Size(max = 2000) String notes) {
    }

    public record SubmitRequest(@NotBlank @Size(max = 5000) String completionNotes,
                                @Valid @Size(max = 200) List<ResultInput> checklistResults) {
    }

    public enum ReviewAction { APPROVE, RETURN }

    public record ReviewRequest(@NotNull ReviewAction decision, @Size(max = 5000) String comments) {
    }

    public record RepairRequest(@Size(max = 200) String title,
                                @Size(max = 5000) String description,
                                Priority priority,
                                LocalDate dueDate,
                                UUID assignedTo) {
    }

    public record WorkOrderResponse(UUID id, long workOrderNumber, String title, String description, WorkType workType,
                                    Priority priority, WorkOrderStatus status, boolean overdue, LocalDate dueDate,
                                    WorkOrder.Source source, UUID assetId, String assetCode, String assetName,
                                    UUID locationId, String locationName, UUID scheduleId,
                                    LocalDate scheduledOccurrenceDate, UUID originWorkOrderId, UUID assignedTo,
                                    String assignedToName, WorkOrder.InspectionOutcome inspectionOutcome,
                                    String completionNotes, UUID createdBy, String createdByName, UUID submittedBy,
                                    String submittedByName, Instant submittedAt, Instant completedAt,
                                    Instant cancelledAt, int reopenCount, Instant createdAt, Instant updatedAt) {
    }

    public record ChecklistItemView(UUID id, String description, boolean required, int sortOrder,
                                    InspectionResult.Value result, String notes, UUID recordedBy,
                                    String recordedByName, Instant recordedAt) {
    }

    public record NoteView(UUID id, UUID authorId, String authorName, String note, Instant createdAt) {
    }

    public record SubmissionView(UUID id, UUID submittedBy, String submittedByName, String completionNotes,
                                 WorkOrder.InspectionOutcome inspectionOutcome, Instant submittedAt) {
    }

    public record ReviewView(UUID id, UUID reviewerId, String reviewerName, WorkOrderRecords.Review.Decision decision,
                             String comments, Instant reviewedAt) {
    }

    public record WorkOrderDetail(WorkOrderResponse workOrder,
                                  List<ChecklistItemView> checklist,
                                  List<NoteView> notes,
                                  List<SubmissionView> submissions,
                                  List<ReviewView> reviews,
                                  List<WorkOrderResponse> repairWorkOrders,
                                  List<AuditController.AuditViews.AuditEntry> timeline,
                                  List<String> allowedActions) {
    }
}
