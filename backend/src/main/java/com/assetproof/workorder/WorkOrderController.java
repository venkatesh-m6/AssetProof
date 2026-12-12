package com.assetproof.workorder;

import com.assetproof.common.ApiResponse;
import com.assetproof.common.PageResponse;
import com.assetproof.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/work-orders")
public class WorkOrderController {

    private final WorkOrderService service;

    public WorkOrderController(WorkOrderService service) {
        this.service = service;
    }

    public record ChecklistItemsRequest(
            @Valid @NotEmpty @Size(max = 100) List<WorkOrderDtos.ChecklistItemInput> items) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> create(@Valid @RequestBody WorkOrderDtos.CreateRequest req) {
        return ApiResponse.ok("Work order created", service.create(CurrentUser.get(), req));
    }

    @GetMapping
    public ApiResponse<PageResponse<WorkOrderDtos.WorkOrderResponse>> list(
            @RequestParam(required = false) List<WorkOrderStatus> status,
            @RequestParam(required = false) UUID locationId,
            @RequestParam(required = false) UUID assetId,
            @RequestParam(required = false) UUID assignedTo,
            @RequestParam(required = false) WorkType workType,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) WorkOrder.Source source,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueTo,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        WorkOrderService.ListFilter filter = new WorkOrderService.ListFilter(status, locationId, assetId, assignedTo,
                workType, priority, source, overdue, dueFrom, dueTo, search);
        return ApiResponse.ok(service.list(CurrentUser.get(), filter, page, size, sort));
    }

    @GetMapping("/{id}")
    public ApiResponse<WorkOrderDtos.WorkOrderDetail> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.detail(CurrentUser.get(), id));
    }

    @PutMapping("/{id}")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> update(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.UpdateRequest req) {
        return ApiResponse.ok("Work order updated", service.update(CurrentUser.get(), id, req));
    }

    @PostMapping("/{id}/assign")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> assign(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.AssignRequest req) {
        return ApiResponse.ok("Technician assigned", service.assign(CurrentUser.get(), id, req.technicianId()));
    }

    @PostMapping("/{id}/start")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> start(@PathVariable UUID id) {
        return ApiResponse.ok("Work started", service.start(CurrentUser.get(), id));
    }

    @PostMapping("/{id}/hold")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> hold(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.ReasonRequest req) {
        return ApiResponse.ok("Work put on hold", service.hold(CurrentUser.get(), id, req.reason()));
    }

    @PostMapping("/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkOrderDtos.NoteView> addNote(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.NoteRequest req) {
        return ApiResponse.ok("Note added", service.addNote(CurrentUser.get(), id, req.note()));
    }

    @PostMapping("/{id}/checklist-items")
    public ApiResponse<WorkOrderDtos.WorkOrderDetail> addChecklistItems(@PathVariable UUID id,
            @Valid @RequestBody ChecklistItemsRequest req) {
        return ApiResponse.ok("Checklist items added", service.addChecklistItems(CurrentUser.get(), id, req.items()));
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> submit(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.SubmitRequest req) {
        return ApiResponse.ok("Work submitted for review", service.submit(CurrentUser.get(), id, req));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> review(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.ReviewRequest req) {
        return ApiResponse.ok("Review recorded", service.review(CurrentUser.get(), id, req));
    }

    @PostMapping("/{id}/reopen")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> reopen(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.ReasonRequest req) {
        return ApiResponse.ok("Work reopened", service.reopen(CurrentUser.get(), id, req.reason()));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<WorkOrderDtos.WorkOrderResponse> cancel(@PathVariable UUID id,
            @Valid @RequestBody WorkOrderDtos.ReasonRequest req) {
        return ApiResponse.ok("Work cancelled", service.cancel(CurrentUser.get(), id, req.reason()));
    }
}
